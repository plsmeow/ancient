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

package meow.ancient.client.navigation.baritone.utils

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.event.events.TickEvent
import meow.ancient.client.navigation.baritone.api.event.listener.AbstractGameEventListener
import meow.ancient.client.navigation.baritone.api.pathing.calc.IPathingControlManager
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.process.IBaritoneProcess
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import java.util.ArrayList
import java.util.Comparator
import java.util.HashSet
import java.util.Objects
import java.util.Optional

open class PathingControlManager(private val baritone: Baritone) : IPathingControlManager {
    private val processes = HashSet<IBaritoneProcess>() // unGh
    private val active: MutableList<IBaritoneProcess> = ArrayList()
    private var inControlLastTick: IBaritoneProcess? = null
    private var inControlThisTick: IBaritoneProcess? = null
    private var command: PathingCommand? = null
    internal var integrationPaused = false
    internal var commandPaused = false

    fun hasActiveProcessOtherThan(excluded: IBaritoneProcess?): Boolean =
        processes.any { it !== excluded && !it.isTemporary() && it.isActive() }

    init {
        baritone.getGameEventHandler().registerEventListener(object : AbstractGameEventListener { // needs to be after all behavior ticks
            override fun onTick(event: TickEvent) {
                if (event.getType() == TickEvent.Type.IN) {
                    postTick()
                }
            }
        })
    }

    override fun registerProcess(process: IBaritoneProcess) {
        process.onLostControl() // make sure it's reset
        processes.add(process)
    }

    open fun cancelEverything() { // called by PathingBehavior on TickEvent Type OUT
        commandPaused = false
        inControlLastTick = null
        inControlThisTick = null
        command = null
        active.clear()
        for (proc in processes) {
            proc.onLostControl()
            if (proc.isActive() && !proc.isTemporary()) { // it's okay only for a temporary thing (like combat pause) to maintain control even if you say to cancel
                throw IllegalStateException(proc.displayName() + " stayed active after being cancelled")
            }
        }
    }

    override fun mostRecentInControl(): Optional<IBaritoneProcess> = Optional.ofNullable(inControlThisTick)

    override fun mostRecentCommand(): Optional<PathingCommand> = Optional.ofNullable(command)

    open fun preTick() {
        if (integrationPaused) {
            command = PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
            return
        }
        inControlLastTick = inControlThisTick
        inControlThisTick = null
        val p = baritone.getPathingBehavior()
        command = executeProcesses()
        if (command == null) {
            p.cancelSegmentIfSafe()
            p.secretInternalSetGoal(null)
            return
        }
        if (!Objects.equals(inControlThisTick, inControlLastTick) && command!!.commandType != PathingCommandType.REQUEST_PAUSE && inControlLastTick != null && !inControlLastTick!!.isTemporary()) {
            // if control has changed from a real process to another real process, and the new process wants to do something
            p.cancelSegmentIfSafe()
            // get rid of the in progress stuff from the last process
        }
        when (command!!.commandType) {
            PathingCommandType.SET_GOAL_AND_PAUSE -> {
                p.secretInternalSetGoalAndPath(command!!)
                p.requestPause()
            }
            PathingCommandType.REQUEST_PAUSE -> p.requestPause()
            PathingCommandType.CANCEL_AND_SET_GOAL -> {
                p.secretInternalSetGoal(command!!.goal)
                p.cancelSegmentIfSafe()
            }
            PathingCommandType.FORCE_REVALIDATE_GOAL_AND_PATH,
            PathingCommandType.REVALIDATE_GOAL_AND_PATH -> {
                if (!p.isPathing() && !p.getInProgress().isPresent) {
                    p.secretInternalSetGoalAndPath(command!!)
                }
            }
            PathingCommandType.SET_GOAL_AND_PATH -> {
                // now this i can do
                if (command!!.goal != null) {
                    p.secretInternalSetGoalAndPath(command!!)
                }
            }
            else -> throw IllegalStateException("Unexpected command type " + command!!.commandType)
        }
    }

    private fun postTick() {
        if (integrationPaused) return
        // if we did this in pretick, it would suck
        // we use the time between ticks as calculation time
        // therefore, we only cancel and recalculate after the tick for the current path has executed
        // "it would suck" means it would actually execute a path every other tick
        if (command == null) {
            return
        }
        val p = baritone.getPathingBehavior()
        when (command!!.commandType) {
            PathingCommandType.FORCE_REVALIDATE_GOAL_AND_PATH -> {
                if (command!!.goal == null || forceRevalidate(command!!.goal!!) || revalidateGoal(command!!.goal!!)) {
                    // pwnage
                    p.softCancelIfSafe()
                }
                p.secretInternalSetGoalAndPath(command!!)
            }
            PathingCommandType.REVALIDATE_GOAL_AND_PATH -> {
                if (Baritone.settings().cancelOnGoalInvalidation.value && (command!!.goal == null || revalidateGoal(command!!.goal!!))) {
                    p.softCancelIfSafe()
                }
                p.secretInternalSetGoalAndPath(command!!)
            }
            else -> {}
        }
    }

    open fun forceRevalidate(newGoal: Goal): Boolean {
        val current = baritone.getPathingBehavior().getCurrent()
        if (current != null) {
            if (newGoal.isInGoal(current.getPath().getDest())) {
                return false
            }
            return !newGoal.equals(current.getPath().getGoal())
        }
        return false
    }

    open fun revalidateGoal(newGoal: Goal): Boolean {
        val current = baritone.getPathingBehavior().getCurrent()
        if (current != null) {
            val intended = current.getPath().getGoal()
            val end = current.getPath().getDest()
            if (intended.isInGoal(end) && !newGoal.isInGoal(end)) {
                // this path used to end in the goal
                // but the goal has changed, so there's no reason to continue...
                return true
            }
        }
        return false
    }

    open fun executeProcesses(): PathingCommand? {
        for (process in processes) {
            if (process.isActive()) {
                if (!active.contains(process)) {
                    // put a newly active process at the very front of the queue
                    active.add(0, process)
                }
            } else {
                active.remove(process)
            }
        }
        // ties are broken by which was added to the beginning of the list first
        active.sortWith(Comparator.comparingDouble(IBaritoneProcess::priority).reversed())
        val iterator = active.iterator()
        while (iterator.hasNext()) {
            val proc = iterator.next()
            val exec = proc.onTick(Objects.equals(proc, inControlLastTick) && baritone.getPathingBehavior().calcFailedLastTick(), baritone.getPathingBehavior().isSafeToCancel())
            if (exec == null) {
                if (proc.isActive()) {
                    throw IllegalStateException(proc.displayName() + " actively returned null PathingCommand")
                }
                // no need to call onLostControl; they are reporting inactive.
            } else if (exec.commandType != PathingCommandType.DEFER) {
                inControlThisTick = proc
                if (!proc.isTemporary()) {
                    iterator.forEachRemaining(IBaritoneProcess::onLostControl)
                }
                return exec
            }
        }
        return null
    }
}
