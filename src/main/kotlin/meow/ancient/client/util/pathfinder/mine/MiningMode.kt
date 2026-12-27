package meow.ancient.client.util.pathfinder.mine

import meow.ancient.client.util.pathfinder.NavigationControls
import meow.ancient.client.util.pathfinder.NavigationMode
import meow.ancient.client.util.pathfinder.PathRenderer
import meow.ancient.client.util.pathfinder.action.BlockActions
import meow.ancient.client.util.pathfinder.ground.GroundNavigator
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.FallingBlock

internal class MiningMode(
    private val player: LocalPlayer,
    private val level: ClientLevel,
    private val controls: NavigationControls,
    private val block: Block
) : NavigationMode {
    private val actions = BlockActions(player, level, controls)
    private val skipped = HashSet<BlockPos>()
    private var search: BlockSearch? = null
    private var target: BlockPos? = null
    private var navigator: GroundNavigator? = null
    private var miningTicks = 0
    private var mined = 0

    override fun tick(): String? {
        if (target == null) {
            val scan = search ?: BlockSearch(level, player.blockPosition(), block, skipped).also { search = it }
            if (!scan.advance()) return null
            val found = scan.result ?: return "No more accessible blocks nearby. Mined: $mined."
            search = null
            target = found
            navigator = GroundNavigator(player, level, controls, actions, found, horizontalOnly = false, mining = true)
        }
        val pos = target ?: return null
        if (!level.hasChunk(pos.x shr 4, pos.z shr 4)) return finishTarget(pos, false)
        if (level.getBlockState(pos).block !== block) return finishTarget(pos, miningTicks > 0)
        if (!actions.canMine(pos)) return "Cannot mine this block. Check your hotbar tools."
        if (pos == player.blockPosition().below() || level.getBlockState(pos.above()).block is FallingBlock ||
            Direction.entries.any { it != Direction.DOWN && !level.getFluidState(pos.relative(it)).isEmpty }) {
            return finishTarget(pos, false)
        }
        when (navigator!!.tick()) {
            GroundNavigator.Status.MOVING -> return null
            GroundNavigator.Status.FAILED -> return finishTarget(pos, false)
            GroundNavigator.Status.ARRIVED -> {
                if (++miningTicks > 400) return finishTarget(pos, false)
                actions.mine(pos)
            }
        }
        return null
    }

    private fun finishTarget(pos: BlockPos, success: Boolean): String? {
        actions.reset()
        if (success) {
            mined++
            skipped.clear()
        } else skipped.add(pos)
        target = null
        navigator = null
        miningTicks = 0
        return if (skipped.size >= 16) "Mining stopped: no accessible target. Mined: $mined." else null
    }

    override fun render() {
        navigator?.render()
        target?.let { PathRenderer.block(it) }
    }

    override fun stop() = actions.reset()
}
