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

package meow.ancient.client.navigation.baritone.command.defaults

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalXZ
import java.util.Arrays
import java.util.stream.Stream

open class ExploreCommand(baritone: IBaritone) : Command(baritone, "explore") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        if (args.hasAny()) args.requireExactly(2) else args.requireMax(0)
        val goal = if (args.hasAny()) args.getDatatypePost(meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeGoalXZ.INSTANCE, ctx.playerFeet()) else GoalXZ(ctx.playerFeet())
        baritone.getExploreProcess().explore(goal.getX(), goal.getZ())
        logDirect(String.format("Exploring from %s", goal.toString()))
    }
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = if (args.hasAtMost(2)) args.tabCompleteDatatype(meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeGoalXZ.INSTANCE) else Stream.empty()
    override fun getShortDesc() = "Explore things"
    override fun getLongDesc(): List<String> = Arrays.asList("Tell Baritone to explore chunks it does not have cached yet by distance.", "If you used explorefilter before this, it will be applied.", "", "Usage:", "> explore - Explore from your current position.", "> explore <x> <z> - Explore from the specified X and Z position.")
}
