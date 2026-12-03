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

package meow.ancient.client.navigation.baritone.behavior

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.behavior.IPathingBehavior
import meow.ancient.client.navigation.baritone.api.event.events.*
import meow.ancient.client.navigation.baritone.api.event.events.type.EventState
import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalXZ
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.Helper
import meow.ancient.client.navigation.baritone.api.utils.PathCalculationResult
import meow.ancient.client.navigation.baritone.api.utils.interfaces.IGoalRenderPos
import meow.ancient.client.navigation.baritone.pathing.calc.AStarPathFinder
import meow.ancient.client.navigation.baritone.pathing.calc.AbstractNodeCostSearch
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.path.PathExecutor
import meow.ancient.client.navigation.baritone.utils.PathRenderer
import meow.ancient.client.navigation.baritone.utils.PathingCommandContext
import meow.ancient.client.navigation.baritone.utils.pathing.Favoring
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import java.util.ArrayList
import java.util.Comparator
import java.util.Objects
import java.util.Optional
import java.util.concurrent.LinkedBlockingQueue

class PathingBehavior(baritone: Baritone) : Behavior(baritone), IPathingBehavior, Helper {
    private var current: PathExecutor? = null
    private var next: PathExecutor? = null
    private var goal: Goal? = null
    private var context: CalculationContext? = null
    private var ticksElapsedSoFar = 0
    private var startPosition: BetterBlockPos? = null
    private var safeToCancel = false
    private var pauseRequestedLastTick = false
    private var unpausedLastTick = false
    private var pausedThisTick = false
    private var cancelRequested = false
    private var calcFailedLastTick = false
    @Volatile private var inProgress: AbstractNodeCostSearch? = null
    private val pathCalcLock = Any()
    private val pathPlanLock = Any()
    private var lastAutoJump = false
    private var expectedSegmentStart: BetterBlockPos? = null
    private val toDispatch = LinkedBlockingQueue<PathEvent>()

    private fun queuePathEvent(event: PathEvent) {
        toDispatch.add(event)
    }

    private fun dispatchEvents() {
        val curr = ArrayList<PathEvent>()
        toDispatch.drainTo(curr)
        calcFailedLastTick = curr.contains(PathEvent.CALC_FAILED)
        for (event in curr) {
            baritone.getGameEventHandler().onPathEvent(event)
        }
    }

    override fun onTick(event: TickEvent) {
        dispatchEvents()
        if (event.getType() == TickEvent.Type.OUT) {
            secretInternalSegmentCancel()
            baritone.getPathingControlManager().cancelEverything()
            return
        }
        expectedSegmentStart = pathStart()
        baritone.getPathingControlManager().preTick()
        tickPath()
        ticksElapsedSoFar++
        dispatchEvents()
    }

    override fun onPlayerSprintState(event: SprintStateEvent) {
        if (isPathing()) {
            event.setState(current!!.isSprinting())
        }
    }

    private fun tickPath() {
        pausedThisTick = false
        if (baritone.getPathingControlManager().integrationPaused) {
            baritone.getInputOverrideHandler().clearAllKeys()
            baritone.getInputOverrideHandler().getBlockBreakHelper().stopBreakingBlock()
            unpausedLastTick = false
            pausedThisTick = true
            return
        }
        if (pauseRequestedLastTick && safeToCancel) {
            pauseRequestedLastTick = false
            if (unpausedLastTick) {
                baritone.getInputOverrideHandler().clearAllKeys()
                baritone.getInputOverrideHandler().getBlockBreakHelper().stopBreakingBlock()
            }
            unpausedLastTick = false
            pausedThisTick = true
            return
        }
        unpausedLastTick = true
        if (cancelRequested) {
            cancelRequested = false
            baritone.getInputOverrideHandler().clearAllKeys()
        }
        synchronized(pathPlanLock) {
            val moduleContext = context
            if (moduleContext != null && moduleContext.javaClass == CalculationContext::class.java &&
                !moduleContext.matchesLiveModules() && (current == null || safeToCancel)) {
                synchronized(pathCalcLock) {
                    inProgress?.cancel()
                    inProgress = null
                    current = null
                    next = null
                    baritone.getInputOverrideHandler().clearAllKeys()
                    baritone.getInputOverrideHandler().getBlockBreakHelper().stopBreakingBlock()
                    context = CalculationContext(baritone, true)
                    if (goal != null && !goal!!.isInGoal(ctx.playerFeet())) {
                        queuePathEvent(PathEvent.CALC_STARTED)
                        findPathInNewThread(expectedSegmentStart!!, true, context!!)
                    }
                }
                return
            }
            synchronized(pathCalcLock) {
                if (inProgress != null) {
                    val calcFrom = inProgress!!.getStart()
                    val currentBest = inProgress!!.bestPathSoFar()
                    if ((current == null || current!!.getPath().getDest() != calcFrom)
                        && calcFrom != ctx.playerFeet() && calcFrom != expectedSegmentStart
                        && (!currentBest.isPresent || (!currentBest.get().positions().contains(ctx.playerFeet()) && !currentBest.get().positions().contains(expectedSegmentStart)))
                    ) {
                        inProgress!!.cancel()
                    }
                }
            }
            if (current == null) {
                return
            }
            safeToCancel = current!!.onTick()
            if (current!!.failed() || current!!.finished()) {
                current = null
                baritone.getInputOverrideHandler().clearAllKeys()
                if (goal == null || goal!!.isInGoal(ctx.playerFeet())) {
                    logDebug("All done. At " + goal)
                    queuePathEvent(PathEvent.AT_GOAL)
                    next = null
                    if (Baritone.settings().disconnectOnArrival.value) {
                        val world = ctx.world()
                        if (world is ClientLevel) {
                            world.disconnect(Component.literal("[Ancient] Arrived at goal!"))
                        }
                    }
                    return
                }
                if (next != null && !next!!.getPath().positions().contains(ctx.playerFeet()) && !next!!.getPath().positions().contains(expectedSegmentStart)) {
                    logDebug("Discarding next path as it does not contain current position")
                    queuePathEvent(PathEvent.DISCARD_NEXT)
                    next = null
                }
                if (next != null) {
                    logDebug("Continuing on to planned next path")
                    queuePathEvent(PathEvent.CONTINUING_ONTO_PLANNED_NEXT)
                    current = next
                    next = null
                    current!!.onTick()
                    return
                }
                synchronized(pathCalcLock) {
                    if (inProgress != null) {
                        queuePathEvent(PathEvent.PATH_FINISHED_NEXT_STILL_CALCULATING)
                        return
                    }
                    queuePathEvent(PathEvent.CALC_STARTED)
                    findPathInNewThread(expectedSegmentStart!!, true, context!!)
                }
                return
            }
            if (safeToCancel && next != null && next!!.snipsnapifpossible()) {
                logDebug("Splicing into planned next path early...")
                queuePathEvent(PathEvent.SPLICING_ONTO_NEXT_EARLY)
                current = next
                next = null
                current!!.onTick()
                return
            }
            if (Baritone.settings().splicePath.value) {
                current = current!!.trySplice(next)
            }
            if (next != null && current!!.getPath().getDest() == next!!.getPath().getDest()) {
                next = null
            }
            synchronized(pathCalcLock) {
                if (inProgress != null) {
                    return
                }
                if (next != null) {
                    return
                }
                if (goal == null || goal!!.isInGoal(current!!.getPath().getDest())) {
                    return
                }
                if (ticksRemainingInSegment(false).get() < Baritone.settings().planningTickLookahead.value) {
                    logDebug("Path almost over. Planning ahead...")
                    queuePathEvent(PathEvent.NEXT_SEGMENT_CALC_STARTED)
                    findPathInNewThread(current!!.getPath().getDest(), false, context!!)
                }
            }
        }
    }

    override fun onPlayerUpdate(event: PlayerUpdateEvent) {
        if (current != null) {
            when (event.getState()) {
                EventState.PRE -> {
                    lastAutoJump = ctx.minecraft().options.autoJump().get()
                    ctx.minecraft().options.autoJump().set(false)
                }
                EventState.POST -> ctx.minecraft().options.autoJump().set(lastAutoJump)
                else -> Unit
            }
        }
    }

    fun secretInternalSetGoal(goal: Goal?) {
        this.goal = goal
    }

    fun secretInternalSetGoalAndPath(command: PathingCommand): Boolean {
        secretInternalSetGoal(command.goal)
        if (goal == null) {
            return false
        }
        if (goal!!.isInGoal(ctx.playerFeet())) {
            return false
        }
        synchronized(pathPlanLock) {
            if (command is PathingCommandContext && context !== command.desiredCalcContext) {
                context = command.desiredCalcContext
            }
            if (current != null) {
                return false
            }
            synchronized(pathCalcLock) {
                if (inProgress != null) {
                    return false
                }
                if (command !is PathingCommandContext) context = CalculationContext(baritone, true)
                queuePathEvent(PathEvent.CALC_STARTED)
                findPathInNewThread(expectedSegmentStart!!, true, context!!)
                return true
            }
        }
    }

    override fun getGoal(): Goal? = goal
    override fun isPathing(): Boolean = hasPath() && !pausedThisTick
    override fun getCurrent(): PathExecutor? = current
    override fun getNext(): PathExecutor? = next
    override fun getInProgress(): Optional<AbstractNodeCostSearch> = Optional.ofNullable(inProgress)

    fun isSafeToCancel(): Boolean {
        if (current == null) {
            return !baritone.getElytraProcess().isActive() || baritone.getElytraProcess().isSafeToCancel()
        }
        return safeToCancel
    }

    fun requestPause() {
        pauseRequestedLastTick = true
    }

    fun cancelSegmentIfSafe(): Boolean {
        if (isSafeToCancel()) {
            secretInternalSegmentCancel()
            return true
        }
        return false
    }

    override fun cancelEverything(): Boolean {
        val doIt = isSafeToCancel()
        if (doIt) {
            secretInternalSegmentCancel()
        }
        baritone.getPathingControlManager().cancelEverything()
        return doIt
    }

    fun calcFailedLastTick(): Boolean = calcFailedLastTick

    fun softCancelIfSafe() {
        synchronized(pathPlanLock) {
            getInProgress().ifPresent(AbstractNodeCostSearch::cancel)
            if (!isSafeToCancel()) {
                return
            }
            current = null
            next = null
        }
        cancelRequested = true
    }

    fun secretInternalSegmentCancel() {
        queuePathEvent(PathEvent.CANCELED)
        synchronized(pathPlanLock) {
            getInProgress().ifPresent(AbstractNodeCostSearch::cancel)
            if (current != null) {
                current = null
                next = null
                baritone.getInputOverrideHandler().clearAllKeys()
                baritone.getInputOverrideHandler().getBlockBreakHelper().stopBreakingBlock()
            }
        }
    }

    override fun forceCancel() {
        cancelEverything()
        secretInternalSegmentCancel()
        synchronized(pathCalcLock) {
            inProgress = null
        }
    }

    fun secretInternalGetCalculationContext(): CalculationContext? = context

    override fun estimatedTicksToGoal(): Optional<Double> {
        val currentPos = ctx.playerFeet()
        if (goal == null || currentPos == null || startPosition == null) {
            return Optional.empty()
        }
        if (goal!!.isInGoal(ctx.playerFeet())) {
            resetEstimatedTicksToGoal()
            return Optional.of(0.0)
        }
        if (ticksElapsedSoFar == 0) {
            return Optional.empty()
        }
        val current = goal!!.heuristic(currentPos.x, currentPos.y, currentPos.z)
        val start = goal!!.heuristic(startPosition!!.x, startPosition!!.y, startPosition!!.z)
        if (current == start) {
            return Optional.empty()
        }
        val eta = Math.abs(current - goal!!.heuristic()) * ticksElapsedSoFar / Math.abs(start - current)
        return Optional.of(eta)
    }

    private fun resetEstimatedTicksToGoal() {
        resetEstimatedTicksToGoal(expectedSegmentStart!!)
    }

    private fun resetEstimatedTicksToGoal(start: BlockPos) {
        resetEstimatedTicksToGoal(BetterBlockPos(start))
    }

    private fun resetEstimatedTicksToGoal(start: BetterBlockPos) {
        ticksElapsedSoFar = 0
        startPosition = start
    }

    fun pathStart(): BetterBlockPos {
        val feet = ctx.playerFeet()
        if (!MovementHelper.canWalkOn(ctx, feet.below())) {
            if (ctx.player().onGround()) {
                val playerX = ctx.player().position().x
                val playerZ = ctx.player().position().z
                val closest = ArrayList<BetterBlockPos>()
                for (dx in -1..1) {
                    for (dz in -1..1) {
                        closest.add(BetterBlockPos(feet.x + dx, feet.y, feet.z + dz))
                    }
                }
                closest.sortWith(Comparator.comparingDouble { pos -> ((pos.x + 0.5) - playerX) * ((pos.x + 0.5) - playerX) + ((pos.z + 0.5) - playerZ) * ((pos.z + 0.5) - playerZ) })
                for (i in 0 until 4) {
                    val possibleSupport = closest[i]
                    val xDist = Math.abs((possibleSupport.x + 0.5) - playerX)
                    val zDist = Math.abs((possibleSupport.z + 0.5) - playerZ)
                    if (xDist > 0.8 && zDist > 0.8) {
                        continue
                    }
                    if (MovementHelper.canWalkOn(ctx, possibleSupport.below()) && MovementHelper.canWalkThrough(ctx, possibleSupport) && MovementHelper.canWalkThrough(ctx, possibleSupport.above())) {
                        return possibleSupport
                    }
                }
            } else {
                if (MovementHelper.canWalkOn(ctx, feet.below().below())) {
                    return feet.below()
                }
            }
        }
        return feet
    }

    private fun findPathInNewThread(start: BlockPos, talkAboutIt: Boolean, context: CalculationContext) {
        if (!Thread.holdsLock(pathCalcLock)) {
            throw IllegalStateException("Must be called with synchronization on pathCalcLock")
        }
        if (inProgress != null) {
            throw IllegalStateException("Already doing it")
        }
        if (!context.safeForThreadedUse) {
            throw IllegalStateException("Improper context thread safety level")
        }
        val goal = this.goal
        if (goal == null) {
            logDebug("no goal")
            return
        }
        val primaryTimeout: Long
        val failureTimeout: Long
        if (current == null) {
            primaryTimeout = Baritone.settings().primaryTimeoutMS.value
            failureTimeout = Baritone.settings().failureTimeoutMS.value
        } else {
            primaryTimeout = Baritone.settings().planAheadPrimaryTimeoutMS.value
            failureTimeout = Baritone.settings().planAheadFailureTimeoutMS.value
        }
        val pathfinder = createPathfinder(start, goal, if (current == null) null else current!!.getPath(), context)
        if (!Objects.equals(pathfinder.getGoal(), goal)) {
            logDebug("Simplifying " + goal.javaClass + " to GoalXZ due to distance")
        }
        inProgress = pathfinder
        val searchPlayer = ctx.player()
        val searchWorld = ctx.world()
        Baritone.getExecutor().execute {
            if (talkAboutIt) {
                logDebug("Starting to search for path from " + start + " to " + goal)
            }
            val calcResult = pathfinder.calculate(primaryTimeout, failureTimeout)
            synchronized(pathPlanLock) {
                if (ctx.minecraft().player !== searchPlayer || ctx.minecraft().level !== searchWorld || inProgress !== pathfinder) return@execute
                val executor = calcResult.getPath().map { p -> PathExecutor(this@PathingBehavior, p) }
                if (current == null) {
                    if (executor.isPresent) {
                        if (executor.get().getPath().positions().contains(expectedSegmentStart)) {
                            queuePathEvent(PathEvent.CALC_FINISHED_NOW_EXECUTING)
                            current = executor.get()
                            resetEstimatedTicksToGoal(start)
                        } else {
                            logDebug("Warning: discarding orphan path segment with incorrect start")
                        }
                    } else {
                        if (calcResult.getType() != PathCalculationResult.Type.CANCELLATION && calcResult.getType() != PathCalculationResult.Type.EXCEPTION) {
                            queuePathEvent(PathEvent.CALC_FAILED)
                        }
                    }
                } else {
                    if (next == null) {
                        if (executor.isPresent) {
                            if (executor.get().getPath().getSrc() == current!!.getPath().getDest()) {
                                queuePathEvent(PathEvent.NEXT_SEGMENT_CALC_FINISHED)
                                next = executor.get()
                            } else {
                                logDebug("Warning: discarding orphan next segment with incorrect start")
                            }
                        } else {
                            queuePathEvent(PathEvent.NEXT_CALC_FAILED)
                        }
                    } else {
                        logDirect("Warning: PathingBehavior illegal state! Discarding invalid path!")
                    }
                }
                if (talkAboutIt && current != null && current!!.getPath() != null) {
                    if (goal.isInGoal(current!!.getPath().getDest())) {
                        logDebug("Finished finding a path from " + start + " to " + goal + ". " + current!!.getPath().getNumNodesConsidered() + " nodes considered")
                    } else {
                        logDebug("Found path segment from " + start + " towards " + goal + ". " + current!!.getPath().getNumNodesConsidered() + " nodes considered")
                    }
                }
                synchronized(pathCalcLock) {
                    inProgress = null
                }
            }
        }
    }

    private fun createPathfinder(start: BlockPos, goal: Goal, previous: IPath?, context: CalculationContext): AbstractNodeCostSearch {
        var transformed = goal
        if (Baritone.settings().simplifyUnloadedYCoord.value && goal is IGoalRenderPos) {
            val pos = goal.getGoalPos()
            if (!context.bsi.worldContainsLoadedChunk(pos.getX(), pos.getZ())) {
                transformed = GoalXZ(pos.getX(), pos.getZ())
            }
        }
        val favoring = Favoring(context.getBaritone().getPlayerContext(), previous, context)
        val feet = ctx.playerFeet()
        var realStart = BetterBlockPos(start)
        val sub = feet.subtract(realStart)
        if (feet.getY() == realStart.getY() && Math.abs(sub.getX()) <= 1 && Math.abs(sub.getZ()) <= 1) {
            realStart = feet
        }
        return AStarPathFinder(realStart, start.getX(), start.getY(), start.getZ(), transformed, favoring, context)
    }

    override fun onRenderPass(event: RenderEvent) {
        PathRenderer.render(event, this)
    }
}
