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

package meow.ancient.client.navigation.baritone.process

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.movement.MovementState
import meow.ancient.client.navigation.baritone.pathing.path.PathExecutor
import meow.ancient.client.navigation.baritone.utils.BaritoneProcessHelper
import java.util.ArrayList
import java.util.Arrays
import java.util.Comparator
import java.util.HashMap
import java.util.stream.Collectors
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.EmptyLevelChunk

class BackfillProcess(baritone: Baritone) : BaritoneProcessHelper(baritone) {

    @JvmField
    var blocksToReplace: HashMap<BlockPos, BlockState>? = HashMap()

    override fun isActive(): Boolean {
        if (ctx.player() == null || ctx.world() == null) {
            return false
        }
        if (!Baritone.settings().backfill.value) {
            return false
        }
        if (Baritone.settings().allowParkour.value) {
            logDirect("Backfill cannot be used with allowParkour true")
            Baritone.settings().backfill.value = false
            return false
        }
        for (pos in ArrayList(blocksToReplace!!.keys)) {
            if (ctx.world().getChunk(pos) is EmptyLevelChunk || ctx.world().getBlockState(pos).getBlock() !== Blocks.AIR) {
                blocksToReplace!!.remove(pos)
            }
        }
        amIBreakingABlockHMMMMMMM()
        baritone.getInputOverrideHandler().clearAllKeys()

        return toFillIn().isNotEmpty()
    }

    override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand {
        if (!isSafeToCancel) {
            return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
        }
        baritone.getInputOverrideHandler().clearAllKeys()
        for (toPlace in toFillIn()) {
            val fake = MovementState()
            when (MovementHelper.attemptToPlaceABlock(fake, baritone, toPlace, false, false)!!) {
                MovementHelper.PlaceResult.NO_OPTION -> continue
                MovementHelper.PlaceResult.READY_TO_PLACE -> {
                    baritone.getInputOverrideHandler().setInputForceState(Input.CLICK_RIGHT, true)
                    return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
                }
                MovementHelper.PlaceResult.ATTEMPTING -> {
                    baritone.getLookBehavior().updateTarget(fake.getTarget().getRotation().get(), true)
                    return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
                }
                else -> throw IllegalStateException()
            }
        }
        return PathingCommand(null, PathingCommandType.DEFER)
    }

    private fun amIBreakingABlockHMMMMMMM() {
        if (!ctx.getSelectedBlock().isPresent() || !baritone.getPathingBehavior().isPathing()) {
            return
        }
        blocksToReplace!!.put(
            ctx.getSelectedBlock().get(),
            ctx.world().getBlockState(ctx.getSelectedBlock().get())
        )
    }

    fun toFillIn(): List<BlockPos> {
        return blocksToReplace!!
            .keys
            .stream()
            .filter { pos: BlockPos -> ctx.world().getBlockState(pos).getBlock() === Blocks.AIR }
            .filter { pos: BlockPos ->
                baritone.getBuilderProcess().placementPlausible(pos, Blocks.DIRT.defaultBlockState())
            }
            .filter { pos: BlockPos -> !partOfCurrentMovement(pos) }
            .sorted(
                Comparator.comparingDouble<BlockPos>(ctx.playerFeet()::distSqr).reversed()
            )
            .collect(Collectors.toList())
    }

    private fun partOfCurrentMovement(pos: BlockPos): Boolean {
        val exec: PathExecutor? = baritone.getPathingBehavior().getCurrent()
        if (exec == null || exec.finished() || exec.failed()) {
            return false
        }
        val movement = exec.getPath().movements().get(exec.getPosition()) as Movement
        return Arrays.asList(*movement.toBreakAll()).contains(pos)
    }

    override fun onLostControl() {
        if (blocksToReplace != null && !blocksToReplace!!.isEmpty()) {
            blocksToReplace!!.clear()
        }
    }

    override fun displayName0(): String {
        return "Backfill"
    }

    override fun isTemporary(): Boolean {
        return true
    }

    override fun priority(): Double {
        return 5.0
    }
}