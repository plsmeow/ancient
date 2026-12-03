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

open class GoalCommand(baritone: IBaritone) : Command(baritone, "goal") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        val process = baritone.getCustomGoalProcess()
        if (args.hasAny() && listOf("reset", "clear", "none").contains(args.peekString())) {
            args.requireMax(1)
            if (process.getGoal() != null) { process.setGoal(null); logDirect("Cleared goal") } else logDirect("There was no goal to clear")
        } else {
            args.requireMax(3)
            val goal: Goal = args.getDatatypePost(RelativeGoal.INSTANCE, ctx.playerFeet())
            process.setGoal(goal)
            logDirect(String.format("Goal: %s", goal.toString()))
        }
    }
    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> {
        val values = mutableListOf<String>()
        if (args.hasExactlyOne()) values.addAll(listOf("reset", "clear", "none", "~"))
        else if (args.hasAtMost(3)) {
            while (args.has(2)) {
                if (args.peekDatatypeOrNull(RelativeCoordinate.INSTANCE) == null) break
                args.get()
                if (!args.has(2)) values.add("~")
            }
        }
        val prefix = args.getString()
        return values.stream().filter { it.startsWith(prefix) }
    }
    override fun getShortDesc() = "Set or clear the goal"
    override fun getLongDesc(): List<String> = listOf("The goal command allows you to set or clear Baritone's goal.", "", "Wherever a coordinate is expected, you can use ~ just like in regular Minecraft commands. Or, you can just use regular numbers.", "", "Usage:", "> goal - Set the goal to your current position", "> goal <reset/clear/none> - Erase the goal", "> goal <y> - Set the goal to a Y level", "> goal <x> <z> - Set the goal to an X,Z position", "> goal <x> <y> <z> - Set the goal to an X,Y,Z position")
}
