/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */
package meow.ancient.client.navigation.baritone.pathing.movement.movements

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.pathing.movement.MovementStatus
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts.Companion.COST_INF
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.Rotation
import meow.ancient.client.navigation.baritone.api.utils.RotationUtils
import meow.ancient.client.navigation.baritone.api.utils.VecUtils
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.movement.MovementState
import meow.ancient.client.navigation.baritone.pathing.movement.MovementState.MovementTarget
import meow.ancient.client.navigation.baritone.utils.pathing.MutableMoveResult
import meow.ancient.module.modules.movement.NoWebModule
import net.minecraft.core.Direction
import net.minecraft.core.Vec3i
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LadderBlock
import net.minecraft.world.level.material.WaterFluid
import net.minecraft.world.phys.Vec3
import java.util.HashSet
import java.util.Optional

open class MovementFall(baritone: IBaritone, src: BetterBlockPos, dest: BetterBlockPos) : Movement(baritone, src, dest, buildPositionsToBreak(src, dest)) {
    override fun calculateCost(context: CalculationContext): Double {
        val result = MutableMoveResult()
        MovementDescend.cost(context, src.x, src.y, src.z, dest.x, dest.z, result)
        if (result.y != dest.y) return COST_INF
        return result.cost
    }

    override fun calculateValidPositions(): Set<BetterBlockPos> {
        val set = HashSet<BetterBlockPos>()
        set.add(src)
        var y = src.y - dest.y
        while (y >= 0) {
            set.add(dest.above(y))
            y--
        }
        return set
    }

    private fun willPlaceBucket(): Boolean {
        val context = CalculationContext(baritone)
        val result = MutableMoveResult()
        return MovementDescend.dynamicFallCost(context, src.x, src.y, src.z, dest.x, dest.z, 0.0, context.get(dest.x, src.y - 2, dest.z), result)
    }

    override fun updateState(state: MovementState): MovementState {
        super.updateState(state)
        if (state.getStatus() != MovementStatus.RUNNING) return state
        val playerFeet = ctx.playerFeet()
        val toDest = RotationUtils.calcRotationFromVec3d(ctx.playerHead(), VecUtils.getBlockPosCenter(dest), ctx.playerRotations())
        var targetRotation: Rotation? = null
        val destState = ctx.world().getBlockState(dest)
        val destBlock = destState.block
        if (ctx.world().getBlockState(dest.below()).`is`(Blocks.MAGMA_BLOCK) && !MovementHelper.hasFrostWalker(ctx) && MovementHelper.steppingOnBlocks(ctx).stream().allMatch { block -> MovementHelper.canWalkThrough(ctx, block) }) state.setInput(Input.SNEAK, true)
        val isWater = destState.fluidState.type is WaterFluid
        if (!isWater && willPlaceBucket() && !playerFeet.equals(dest)) {
            if (!Inventory.isHotbarSlot(ctx.player().inventory.findSlotMatchingItem(STACK_BUCKET_WATER)) || ctx.world().dimension() === Level.NETHER) return state.setStatus(MovementStatus.UNREACHABLE)
            if (ctx.player().position().y - dest.y < ctx.playerController().getBlockReachDistance() && !ctx.player().onGround()) {
                ctx.player().inventory.setSelectedSlot(ctx.player().inventory.findSlotMatchingItem(STACK_BUCKET_WATER))
                targetRotation = Rotation(toDest.getYaw(), 90.0f)
                if (ctx.isLookingAt(dest) || ctx.isLookingAt(dest.below())) state.setInput(Input.CLICK_RIGHT, true)
            }
        }
        if (!MovementHelper.openDoors(ctx, state, src, BetterBlockPos(dest.x, src.y, dest.z))) return state
        if (targetRotation != null) state.setTarget(MovementTarget(targetRotation, true))
        else state.setTarget(MovementTarget(toDest, false))
        if (playerFeet.equals(dest) && (ctx.player().position().y - playerFeet.y < 0.094 || isWater)) {
            if (isWater) {
                if (Inventory.isHotbarSlot(ctx.player().inventory.findSlotMatchingItem(STACK_BUCKET_EMPTY))) {
                    ctx.player().inventory.setSelectedSlot(ctx.player().inventory.findSlotMatchingItem(STACK_BUCKET_EMPTY))
                    if (ctx.player().deltaMovement.y >= 0) return state.setInput(Input.CLICK_RIGHT, true)
                    else return state
                } else {
                    if (ctx.player().deltaMovement.y >= 0) return state.setStatus(MovementStatus.SUCCESS)
                }
            } else return state.setStatus(MovementStatus.SUCCESS)
        }
        val destCenter = VecUtils.getBlockPosCenter(dest)
        if (Math.abs(ctx.player().position().x + ctx.player().deltaMovement.x - destCenter.x) > 0.1 || Math.abs(ctx.player().position().z + ctx.player().deltaMovement.z - destCenter.z) > 0.1) {
            if (!ctx.player().onGround() && Math.abs(ctx.player().deltaMovement.y) > 0.4) state.setInput(Input.SNEAK, true)
            state.setInput(Input.MOVE_FORWARD, true)
        }
        var avoid: Vec3i? = Optional.ofNullable(avoid()).map(Direction::getUnitVec3i).orElse(null)
        if (avoid == null) {
            avoid = src.subtract(dest)
        } else {
            val dist = Math.abs(avoid.x * (destCenter.x - avoid.x / 2.0 - ctx.player().position().x)) + Math.abs(avoid.z * (destCenter.z - avoid.z / 2.0 - ctx.player().position().z))
            if (dist < 0.6) state.setInput(Input.MOVE_FORWARD, true)
            else if (!ctx.player().onGround()) state.setInput(Input.SNEAK, false)
        }
        if (targetRotation == null) {
            val destCenterOffset = Vec3(destCenter.x + 0.125 * avoid.x, destCenter.y, destCenter.z + 0.125 * avoid.z)
            state.setTarget(MovementTarget(RotationUtils.calcRotationFromVec3d(ctx.playerHead(), destCenterOffset, ctx.playerRotations()), false))
        }
        if (NoWebModule.isEnabled() && NoWebModule.isInsideCobweb() && ctx.player().y > dest.y) {
            state.setInput(Input.SNEAK, true)
        }
        return state
    }

    private fun avoid(): Direction? {
        var i = 0
        while (i < 15) {
            val state = ctx.world().getBlockState(ctx.playerFeet().below(i))
            if (state.block === Blocks.LADDER) return state.getValue(LadderBlock.FACING)
            i++
        }
        return null
    }

    public override fun safeToCancel(state: MovementState): Boolean = ctx.playerFeet().equals(src) || state.getStatus() != MovementStatus.RUNNING

    override fun prepared(state: MovementState): Boolean {
        if (state.getStatus() == MovementStatus.WAITING) return true
        var i = 0
        while (i < 4 && i < positionsToBreak.size) {
            if (!MovementHelper.canWalkThrough(ctx, positionsToBreak[i])) return super.prepared(state)
            i++
        }
        return true
    }

    companion object {
        private val STACK_BUCKET_WATER = ItemStack(Items.WATER_BUCKET)
        private val STACK_BUCKET_EMPTY = ItemStack(Items.BUCKET)
        private fun buildPositionsToBreak(src: BetterBlockPos, dest: BetterBlockPos): Array<BetterBlockPos> {
            val diffX = src.x - dest.x
            val diffZ = src.z - dest.z
            val diffY = Math.abs(src.y - dest.y)
            return Array(diffY + 2) { i -> BetterBlockPos(src.x - diffX, src.y + 1 - i, src.z - diffZ) }
        }
    }
}
