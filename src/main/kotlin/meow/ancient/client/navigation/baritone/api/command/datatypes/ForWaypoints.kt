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

package meow.ancient.client.navigation.baritone.api.command.datatypes

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.cache.IWaypoint
import meow.ancient.client.navigation.baritone.api.cache.IWaypointCollection
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import java.util.Arrays
import java.util.Comparator
import java.util.stream.Stream

enum class ForWaypoints : IDatatypeFor<Array<IWaypoint>> {
    INSTANCE;

    @Throws(CommandException::class)
    override fun get(ctx: IDatatypeContext): Array<IWaypoint> {
        val input = ctx.getConsumer().getString()
        val tag = IWaypoint.Tag.getByName(input)
        return if (tag == null) getWaypointsByName(ctx.getBaritone(), input) else getWaypointsByTag(ctx.getBaritone(), tag)
    }

    @Throws(CommandException::class)
    override fun tabComplete(ctx: IDatatypeContext): Stream<String> = TabCompleteHelper()
        .append(*getWaypointNames(ctx.getBaritone()))
        .sortAlphabetically()
        .prepend(*IWaypoint.Tag.getAllNames())
        .filterPrefix(ctx.getConsumer().getString())
        .stream()

    companion object {
        @JvmStatic fun waypoints(baritone: IBaritone): IWaypointCollection = baritone.getWorldProvider().getCurrentWorld()!!.getWaypoints()
        @JvmStatic fun getWaypoints(baritone: IBaritone): Array<IWaypoint> = waypoints(baritone).getAllWaypoints().stream()
            .sorted(Comparator.comparingLong<IWaypoint> { it.getCreationTimestamp() }.reversed())
            .toArray { size -> arrayOfNulls<IWaypoint>(size) }
        @JvmStatic fun getWaypointNames(baritone: IBaritone): Array<String> = Arrays.stream(getWaypoints(baritone))
            .map { it.getName() }.filter { it.isNotEmpty() }
            .toArray { size -> arrayOfNulls<String>(size) }
        @JvmStatic fun getWaypointsByTag(baritone: IBaritone, tag: IWaypoint.Tag): Array<IWaypoint> = waypoints(baritone).getByTag(tag).stream()
            .sorted(Comparator.comparingLong<IWaypoint> { it.getCreationTimestamp() }.reversed())
            .toArray { size -> arrayOfNulls<IWaypoint>(size) }
        @JvmStatic fun getWaypointsByName(baritone: IBaritone, name: String): Array<IWaypoint> = Arrays.stream(getWaypoints(baritone))
            .filter { it.getName().equals(name, ignoreCase = true) }
            .toArray { size -> arrayOfNulls<IWaypoint>(size) }
    }
}
