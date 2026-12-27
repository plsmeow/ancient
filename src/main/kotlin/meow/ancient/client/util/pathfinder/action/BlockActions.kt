package meow.ancient.client.util.pathfinder.action

import meow.ancient.client.util.combat.BlockFaceResolver
import meow.ancient.client.util.pathfinder.NavigationControls
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.protocol.game.ServerboundPunchPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.FallingBlock
import net.minecraft.world.level.block.LiquidBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext

internal class BlockActions(
    private val player: LocalPlayer,
    private val level: ClientLevel,
    private val controls: NavigationControls
) {
    private val mc = Minecraft.getInstance()
    private var originalSlot = -1
    private var mining: BlockPos? = null

    companion object {
        private var active: BlockActions? = null
        private var vanillaCall = false

        @JvmStatic fun isVanillaCall() = vanillaCall
        @JvmStatic fun keepMining() = active != null
    }

    fun reset() {
        if (active === this) {
            active = null
            if (mc.player === player && mc.level === level) mc.gameMode?.stopDestroyBlock()
        }
        mining = null
        if (originalSlot >= 0) {
            player.inventory.selectedSlot = originalSlot
            originalSlot = -1
        }
    }

    private fun select(slot: Int) {
        if (player.inventory.selectedSlot == slot) return
        if (originalSlot < 0) originalSlot = player.inventory.selectedSlot
        player.inventory.selectedSlot = slot
    }

    private fun toolSlot(state: BlockState, pos: BlockPos): Int {
        val selected = player.inventory.selectedSlot
        var best = -1
        var speed = -1f
        for (slot in 0..8) {
            val stack = player.inventory.getItem(slot)
            if (!stack.canDestroyBlock(state, level, pos, player)) continue
            if (!player.isCreative && state.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(state)) continue
            val candidate = stack.getDestroySpeed(state)
            if (candidate > speed || candidate == speed && slot == selected) {
                best = slot
                speed = candidate
            }
        }
        return best
    }

    fun canMine(pos: BlockPos): Boolean {
        val state = level.getBlockState(pos)
        return (player.isCreative || state.getDestroySpeed(level, pos) >= 0f) && toolSlot(state, pos) >= 0
    }

    fun reachable(pos: BlockPos): Boolean = aimPoint(pos) != null

    fun mine(pos: BlockPos): Boolean {
        if (mining != pos) reset()
        val state = level.getBlockState(pos)
        if (state.isAir || state.block is LiquidBlock) {
            reset()
            return true
        }
        val mode = mc.gameMode ?: return false
        val slot = toolSlot(state, pos)
        if (slot < 0 || player.isUsingItem || player.blockActionRestricted(level, pos, mode.playerMode) ||
            !player.isCreative && state.getDestroySpeed(level, pos) < 0f) {
            reset()
            return false
        }
        val point = aimPoint(pos)
        val hit = point?.let { aim(pos, it) }
        if (hit == null) {
            reset()
            return false
        }
        select(slot)
        val animation = player.mainHandItem.attackAnimation
        vanillaCall = true
        val accepted = try {
            mode.continueDestroyBlock(pos, hit.direction)
        } finally {
            vanillaCall = false
        }
        if (accepted) {
            player.swing(InteractionHand.MAIN_HAND, animation, false)
            player.connection.send(ServerboundPunchPacket.INSTANCE)
        }
        if (accepted && mode.isDestroying) {
            mining = pos.immutable()
            active = this
        } else reset()
        return false
    }

    private fun supportSlot(): Int {
        val selected = player.inventory.selectedSlot
        for (offset in 0..8) {
            val slot = (selected + offset) % 9
            val stack = player.inventory.getItem(slot)
            val block = (stack.item as? BlockItem)?.block ?: continue
            if (stack.isEmpty || block is FallingBlock || block == Blocks.MAGMA_BLOCK) continue
            val state = block.defaultBlockState()
            if (!state.hasBlockEntity() && state.isCollisionShapeFullBlock(level, player.blockPosition())) return slot
        }
        return -1
    }

    fun canPlace(): Boolean = supportSlot() >= 0

    fun place(pos: BlockPos): Boolean {
        reset()
        val state = level.getBlockState(pos)
        if (!state.canBeReplaced()) return state.isCollisionShapeFullBlock(level, pos)
        controls.sneak = true
        val mode = mc.gameMode ?: return false
        if (player.isUsingItem || !level.worldBorder.isWithinBounds(pos) || level.isOutsideBuildHeight(pos)) return false
        val slot = supportSlot()
        if (slot < 0) return false
        for (direction in Direction.entries) {
            val support = pos.relative(direction)
            if (level.getBlockState(support).canBeReplaced()) continue
            val face = direction.opposite
            val point = aimPoint(support, face) ?: continue
            val hit = aim(support, point, face) ?: return false
            if (face != Direction.UP && !player.isShiftKeyDown) return false
            val stack = player.inventory.getItem(slot)
            val context = BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit)
            if (!context.canPlace() || context.clickedPos != pos) continue
            val placed = (stack.item as BlockItem).block.getStateForPlacement(context) ?: continue
            if (!placed.isCollisionShapeFullBlock(level, pos) || !placed.canSurvive(level, pos) ||
                !level.isUnobstructed(placed, pos, CollisionContext.placementContext(player))) continue
            select(slot)
            try {
                val animation = stack.interactAnimation
                val result = mode.useItemOn(player, InteractionHand.MAIN_HAND, hit)
                if (result is InteractionResult.Success && result.swingSource() == InteractionResult.SwingSource.PREDICTED) {
                    player.swing(InteractionHand.MAIN_HAND, animation, false)
                }
            } finally {
                reset()
            }
            break
        }
        return false
    }

    private fun aim(pos: BlockPos, point: Vec3, face: Direction? = null): BlockHitResult? {
        if (!controls.lookAt(point)) return null
        val eyes = player.eyePosition
        val end = eyes.add(controls.rotation.toDirectionVec().scale(player.blockInteractionRange()))
        val hit = level.clip(ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player))
        return hit.takeIf { it.matches(pos, face) }
    }

    private fun BlockHitResult.matches(pos: BlockPos, face: Direction?): Boolean =
        type == HitResult.Type.BLOCK && blockPos == pos && (face == null || direction == face && !isInside)

    private fun aimPoint(pos: BlockPos, face: Direction? = null): Vec3? {
        val eye = player.eyePosition
        val reach = player.blockInteractionRange()
        if (!level.worldBorder.isWithinBounds(pos) || AABB(pos).distanceToSqr(eye) > reach * reach) return null
        val context = CollisionContext.of(player)
        fun shape(block: BlockPos) = level.getBlockState(block).getShape(level, block, context)
        fun trace(start: Vec3, end: Vec3) =
            level.clip(ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player))
                .takeIf { it.type == HitResult.Type.BLOCK }
        val target = shape(pos)
        if (target.isEmpty) return null
        if (face == null) {
            val hit = trace(eye, target.bounds().move(pos).center)
            if (hit != null && hit.blockPos == pos && eye.distanceToSqr(hit.location) <= reach * reach) return hit.location
        }
        val hit = BlockFaceResolver.find(eye, pos, target.toAabbs().map { it.move(pos) }, reach, face,
            trace = ::trace, shapes = { block -> shape(block).toAabbs().map { it.move(block) } }) ?: return null
        return hit.location
    }
}
