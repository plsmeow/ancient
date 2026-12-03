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
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.process.ICustomGoalProcess
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import meow.ancient.client.navigation.baritone.utils.BaritoneProcessHelper
import net.minecraft.ChatFormatting
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.network.chat.Component

class CustomGoalProcess(baritone: Baritone) : BaritoneProcessHelper(baritone), ICustomGoalProcess {

    private var goal: Goal? = null

    private var mostRecentGoal: Goal? = null

    private var state: State? = null

    override fun setGoal(goal: Goal?) {
        this.goal = goal
        this.mostRecentGoal = goal
        if (baritone.getElytraProcess().isActive()) {
            try {
                baritone.getElytraProcess().pathTo(goal)
            } catch (e: IllegalArgumentException) {
                logDirect("Failed to update elytra goal because: " + e.message, ChatFormatting.RED)
            }
        }
        if (this.state == State.NONE) {
            this.state = State.GOAL_SET
        }
        if (this.state == State.EXECUTING) {
            this.state = State.PATH_REQUESTED
        }
    }

    override fun path() {
        this.state = State.PATH_REQUESTED
    }

    override fun getGoal(): Goal? {
        return this.goal
    }

    override fun mostRecentGoal(): Goal? {
        return this.mostRecentGoal
    }

    override fun isActive(): Boolean {
        return this.state != State.NONE
    }

    override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand {
        when (this.state!!) {
            State.GOAL_SET -> {
                return PathingCommand(this.goal, PathingCommandType.CANCEL_AND_SET_GOAL)
            }

            State.PATH_REQUESTED -> {
                val ret = PathingCommand(this.goal, PathingCommandType.FORCE_REVALIDATE_GOAL_AND_PATH)
                this.state = State.EXECUTING
                return ret
            }

            State.EXECUTING -> {
                if (calcFailed) {
                    onLostControl()
                    return PathingCommand(this.goal, PathingCommandType.CANCEL_AND_SET_GOAL)
                }
                if (this.goal == null || (this.goal!!.isInGoal(ctx.playerFeet()) && this.goal!!.isInGoal(baritone.getPathingBehavior().pathStart()))) {
                    onLostControl()
                    if (Baritone.settings().disconnectOnArrival.value) {
                        val world = ctx.world()
                        if (world is ClientLevel) {
                            world.disconnect(Component.literal("[Ancient] Arrived at goal!"))
                        }
                    }
                    if (Baritone.settings().notificationOnPathComplete.value) {
                        logNotification("Pathing complete", false)
                    }
                    return PathingCommand(this.goal, PathingCommandType.CANCEL_AND_SET_GOAL)
                }
                return PathingCommand(this.goal, PathingCommandType.SET_GOAL_AND_PATH)
            }

            else -> {
                throw IllegalStateException("Unexpected state " + this.state)
            }
        }
    }

    override fun onLostControl() {
        this.state = State.NONE
        this.goal = null
    }

    override fun displayName0(): String {
        return "Custom Goal " + this.goal
    }

    protected enum class State {
        NONE,
        GOAL_SET,
        PATH_REQUESTED,
        EXECUTING
    }
}