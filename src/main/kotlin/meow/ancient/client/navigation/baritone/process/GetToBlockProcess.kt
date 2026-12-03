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
import meow.ancient.client.navigation.baritone.api.pathing.goals.*
import meow.ancient.client.navigation.baritone.api.process.IGetToBlockProcess
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMeta
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMetaLookup
import meow.ancient.client.navigation.baritone.api.utils.Rotation
import meow.ancient.client.navigation.baritone.api.utils.RotationUtils
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.utils.BaritoneProcessHelper
import net.minecraft.core.BlockPos
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import java.util.*

class GetToBlockProcess(baritone: Baritone) : BaritoneProcessHelper(baritone), IGetToBlockProcess {

    private var gettingTo: BlockOptionalMeta? = null
    private var knownLocations: MutableList<BlockPos>? = null
    private var blacklist: MutableList<BlockPos>? = null
    private var start: BlockPos? = null

    private var tickCount: Int = 0
    private var arrivalTickCount: Int = 0

    open override fun getToBlock(block: BlockOptionalMeta) {
        onLostControl()
        gettingTo = block
        start = ctx.playerFeet()
        blacklist = ArrayList()
        arrivalTickCount = 0
        rescan(ArrayList(), GetToBlockCalculationContext(false))
    }

    open override fun isActive(): Boolean {
        return gettingTo !== null
    }

    @Synchronized
    open override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand {
        if (knownLocations === null) {
            rescan(ArrayList(), GetToBlockCalculationContext(false))
        }
        if (knownLocations!!.isEmpty()) {
            if (Baritone.settings().exploreForBlocks.value && !calcFailed) {
                return PathingCommand(
                    object : GoalRunAway(1.0, start!!) {
                        override fun isInGoal(x: Int, y: Int, z: Int): Boolean {
                            return false
                        }

                        override fun heuristic(): Double {
                            return Double.NEGATIVE_INFINITY
                        }
                    },
                    PathingCommandType.FORCE_REVALIDATE_GOAL_AND_PATH
                )
            }
            logDirect("No known locations of " + gettingTo + ", canceling GetToBlock")
            if (isSafeToCancel) {
                onLostControl()
            }
            return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
        }
        val goal: Goal = GoalComposite(
            knownLocations!!.stream()
                .map { pos: BlockPos -> createGoal(pos) }
                .toArray<Goal> { size: Int -> arrayOfNulls<Goal>(size) }
        )
        if (calcFailed) {
            if (Baritone.settings().blacklistClosestOnFailure.value) {
                logDirect("Unable to find any path to " + gettingTo + ", blacklisting presumably unreachable closest instances...")
                blacklistClosest()
                return onTick(false, isSafeToCancel)
            } else {
                logDirect("Unable to find any path to " + gettingTo + ", canceling GetToBlock")
                if (isSafeToCancel) {
                    onLostControl()
                }
                return PathingCommand(goal, PathingCommandType.CANCEL_AND_SET_GOAL)
            }
        }
        val mineGoalUpdateInterval: Int = Baritone.settings().mineGoalUpdateInterval.value
        if (mineGoalUpdateInterval != 0 && tickCount++ % mineGoalUpdateInterval == 0) {
            val current: MutableList<BlockPos> = ArrayList(knownLocations!!)
            val context: CalculationContext = GetToBlockCalculationContext(true)
            Baritone.getExecutor().execute { rescan(current, context) }
        }
        if (goal.isInGoal(ctx.playerFeet()) &&
            goal.isInGoal(baritone.getPathingBehavior().pathStart()) &&
            isSafeToCancel
        ) {
            if (rightClickOnArrival(gettingTo!!.getBlock())) {
                if (rightClick()) {
                    onLostControl()
                    return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
                }
            } else {
                onLostControl()
                return PathingCommand(null, PathingCommandType.CANCEL_AND_SET_GOAL)
            }
        }
        return PathingCommand(goal, PathingCommandType.REVALIDATE_GOAL_AND_PATH)
    }

    @Synchronized
    open override fun blacklistClosest(): Boolean {
        val newBlacklist: MutableList<BlockPos> = ArrayList()
        knownLocations!!.stream()
            .min(Comparator.comparingDouble<BlockPos>(ctx.playerFeet()::distSqr))
            .ifPresent { pos: BlockPos -> newBlacklist.add(pos) }
        outer@ while (true) {
            for (known in knownLocations!!) {
                for (blacklist in newBlacklist) {
                    if (areAdjacent(known, blacklist)) {
                        newBlacklist.add(known)
                        knownLocations!!.remove(known)
                        continue@outer
                    }
                }
            }
            when (newBlacklist.size) {
                else -> break@outer
            }
        }
        logDebug("Blacklisting unreachable locations " + newBlacklist)
        blacklist!!.addAll(newBlacklist)
        return !newBlacklist.isEmpty()
    }

    open inner class GetToBlockCalculationContext(forUseOnAnotherThread: Boolean) :
        CalculationContext(this@GetToBlockProcess.baritone, forUseOnAnotherThread) {

        open override fun breakCostMultiplierAt(x: Int, y: Int, z: Int, current: BlockState): Double {
            return 1.0
        }
    }

    private fun areAdjacent(posA: BlockPos, posB: BlockPos): Boolean {
        val diffX: Int = Math.abs(posA.getX() - posB.getX())
        val diffY: Int = Math.abs(posA.getY() - posB.getY())
        val diffZ: Int = Math.abs(posA.getZ() - posB.getZ())
        return (diffX + diffY + diffZ) == 1
    }

    @Synchronized
    open override fun onLostControl() {
        gettingTo = null
        knownLocations = null
        start = null
        blacklist = null
        baritone.getInputOverrideHandler().clearAllKeys()
    }

    open override fun displayName0(): String {
        if (knownLocations!!.isEmpty()) {
            return "Exploring randomly to find " + gettingTo + ", no known locations"
        }
        return "Get To " + gettingTo + ", " + knownLocations!!.size + " known locations"
    }

    private fun rescan(known: MutableList<BlockPos>, context: CalculationContext) {
        val target: BlockOptionalMeta
        val blacklistSnapshot: MutableList<BlockPos>
        synchronized(this) {
            target = gettingTo ?: return
            blacklistSnapshot = ArrayList(blacklist!!)
        }
        val positions: MutableList<BlockPos> = MineProcess.searchWorld(
            context,
            BlockOptionalMetaLookup(target),
            64,
            known,
            blacklistSnapshot,
            Collections.emptyList()
        )
        synchronized(this) {
            if (gettingTo !== target) {
                return
            }
            positions.removeIf(blacklist!!::contains)
            knownLocations = positions
        }
    }

    private fun createGoal(pos: BlockPos): Goal {
        if (walkIntoInsteadOfAdjacent(gettingTo!!.getBlock())) {
            return GoalTwoBlocks(pos)
        }
        if (blockOnTopMustBeRemoved(gettingTo!!.getBlock()) &&
            MovementHelper.isBlockNormalCube(baritone.bsi!!.get0(pos.above()))
        ) {
            return GoalBlock(pos.above())
        }
        return GoalGetToBlock(pos)
    }

    private fun rightClick(): Boolean {
        for (pos in knownLocations!!) {
            val reachable: Optional<Rotation> = RotationUtils.reachable(
                ctx,
                pos,
                ctx.playerController().getBlockReachDistance()
            )
            if (reachable.isPresent()) {
                baritone.getLookBehavior().updateTarget(reachable.get(), true)
                if (knownLocations!!.contains(ctx.getSelectedBlock().orElse(null))) {
                    baritone.getInputOverrideHandler().setInputForceState(Input.CLICK_RIGHT, true)
                    System.out.println(ctx.player().containerMenu)
                    if (ctx.player().containerMenu !is InventoryMenu) {
                        return true
                    }
                }
                if (arrivalTickCount++ > 20) {
                    logDirect("Right click timed out")
                    return true
                }
                return false
            }
        }
        logDirect("Arrived but failed to right click open")
        return true
    }

    private fun walkIntoInsteadOfAdjacent(block: Block): Boolean {
        if (!Baritone.settings().enterPortal.value) {
            return false
        }
        return block === Blocks.NETHER_PORTAL
    }

    private fun rightClickOnArrival(block: Block): Boolean {
        if (!Baritone.settings().rightClickContainerOnArrival.value) {
            return false
        }
        return block === Blocks.CRAFTING_TABLE ||
            block === Blocks.FURNACE ||
            block === Blocks.BLAST_FURNACE ||
            block === Blocks.ENDER_CHEST ||
            block === Blocks.CHEST ||
            block === Blocks.TRAPPED_CHEST
    }

    private fun blockOnTopMustBeRemoved(block: Block): Boolean {
        if (!rightClickOnArrival(block)) {
            return false
        }
        return block === Blocks.ENDER_CHEST || block === Blocks.CHEST || block === Blocks.TRAPPED_CHEST
    }
}