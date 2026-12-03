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
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidTypeException
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeFile
import java.io.File
import java.nio.file.NoSuchFileException
import java.util.stream.Stream
import com.google.gson.JsonSyntaxException

open class FarmCommand(baritone: IBaritone) : Command(baritone, "farm") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMax(2)
        var range = 0
        var origin: meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos? = null
        if (args.has(1)) range = args.getAs(Int::class.java)
        if (args.has(1)) {
            val waypoints = args.getDatatypeFor(meow.ancient.client.navigation.baritone.api.command.datatypes.ForWaypoints.INSTANCE)
            val waypoint = when (waypoints.size) { 0 -> throw CommandInvalidStateException("No waypoints found"); 1 -> waypoints[0]; else -> throw CommandInvalidStateException("Multiple waypoints were found") }
            origin = waypoint.getLocation()
        }
        baritone.getFarmProcess().farm(range, origin)
        logDirect("Farming")
    }
    override fun tabComplete(label: String, args: IArgConsumer) = Stream.empty<String>()
    override fun getShortDesc() = "Farm nearby crops"
    override fun getLongDesc(): List<String> = listOf("The farm command starts farming nearby plants. It harvests mature crops and plants new ones.", "", "Usage:", "> farm - farms every crop it can find.", "> farm <range> - farm crops within range from the starting position.", "> farm <range> <waypoint> - farm crops within range from waypoint.")
}
