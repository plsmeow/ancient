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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone. If not, see <https://www.gnu.org/licenses/>.
 */

package meow.ancient.client.navigation.baritone.command.defaults

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidStateException
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeCoordinate
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeGoal
import meow.ancient.client.navigation.baritone.api.command.datatypes.ForBlockOptionalMeta
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalInverted
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import java.util.stream.Stream

open class InvertCommand(baritone: IBaritone) : Command(baritone, "invert") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMax(0)
        val process = baritone.getCustomGoalProcess()
        var goal: Goal = process.getGoal() ?: throw CommandInvalidStateException("No goal")
        goal = if (goal is GoalInverted) goal.origin else GoalInverted(goal)
        process.setGoalAndPath(goal)
        logDirect(String.format("Goal: %s", goal.toString()))
    }
    override fun tabComplete(label: String, args: IArgConsumer) = Stream.empty<String>()
    override fun getShortDesc() = "Invert the current goal"
    override fun getLongDesc(): List<String> = listOf("Inverts the current goal.", "", "Usage:", "> invert")
}
