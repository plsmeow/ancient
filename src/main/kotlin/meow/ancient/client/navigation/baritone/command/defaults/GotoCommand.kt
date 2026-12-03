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
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeCoordinate
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeGoal
import meow.ancient.client.navigation.baritone.api.command.datatypes.ForBlockOptionalMeta
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import java.util.stream.Stream

open class GotoCommand protected constructor(baritone: IBaritone) : Command(baritone, "goto") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        if (args.peekDatatypeOrNull(RelativeCoordinate.INSTANCE) != null) {
            args.requireMax(3)
            val origin: BetterBlockPos = ctx.playerFeet()
            val goal: Goal = args.getDatatypePost(RelativeGoal.INSTANCE, origin)
            logDirect(String.format("Going to: %s", goal.toString()))
            baritone.getCustomGoalProcess().setGoalAndPath(goal)
            return
        }
        args.requireMax(1)
        val destination = args.getDatatypeFor(ForBlockOptionalMeta.INSTANCE)
        baritone.getGetToBlockProcess().getToBlock(destination)
    }
    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> { args.requireMax(1); return args.tabCompleteDatatype(ForBlockOptionalMeta.INSTANCE) }
    override fun getShortDesc() = "Go to a coordinate or block"
    override fun getLongDesc(): List<String> = listOf("The goto command tells Baritone to head towards a given goal or block.", "", "Wherever a coordinate is expected, you can use ~ just like in regular Minecraft commands. Or, you can just use regular numbers.", "", "Usage:", "> goto <block> - Go to a block, wherever it is in the world", "> goto <y> - Go to a Y level", "> goto <x> <z> - Go to an X,Z position", "> goto <x> <y> <z> - Go to an X,Y,Z position")

    companion object {
        internal fun create(baritone: IBaritone): GotoCommand = GotoCommand(baritone)
    }
}
