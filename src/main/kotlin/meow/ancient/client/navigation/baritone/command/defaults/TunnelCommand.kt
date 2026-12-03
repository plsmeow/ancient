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

open class TunnelCommand(baritone: IBaritone) : Command(baritone, "tunnel") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMax(3)
        if (args.hasExactly(3)) {
            var cont = true
            var height = args.getAs(Int::class.java)
            var width = args.getAs(Int::class.java)
            val depth = args.getAs(Int::class.java)
            if (width < 1 || height < 2 || depth < 1 || height > ctx.world().maxY) {
                logDirect("Width and depth must at least be 1 block; Height must at least be 2 blocks, and cannot be greater than the build limit."); cont = false
            }
            if (cont) {
                height--; width--
                val feet = ctx.playerFeet()
                val facing = ctx.player().direction
                val addition = if (width % 2 == 0) 0 else 1
                val pair = when (facing) {
                    net.minecraft.core.Direction.EAST -> net.minecraft.core.BlockPos(feet.x, feet.y, feet.z - width / 2) to net.minecraft.core.BlockPos(feet.x + depth, feet.y + height, feet.z + width / 2 + addition)
                    net.minecraft.core.Direction.WEST -> net.minecraft.core.BlockPos(feet.x, feet.y, feet.z + width / 2 + addition) to net.minecraft.core.BlockPos(feet.x - depth, feet.y + height, feet.z - width / 2)
                    net.minecraft.core.Direction.NORTH -> net.minecraft.core.BlockPos(feet.x - width / 2, feet.y, feet.z) to net.minecraft.core.BlockPos(feet.x + width / 2 + addition, feet.y + height, feet.z - depth)
                    net.minecraft.core.Direction.SOUTH -> net.minecraft.core.BlockPos(feet.x + width / 2 + addition, feet.y, feet.z) to net.minecraft.core.BlockPos(feet.x - width / 2, feet.y + height, feet.z + depth)
                    else -> throw IllegalStateException("Unexpected value: $facing")
                }
                logDirect(String.format("Creating a tunnel %s block(s) high, %s block(s) wide, and %s block(s) deep", height + 1, width + 1, depth))
                baritone.getBuilderProcess().clearArea(pair.first, pair.second)
            }
        } else {
            val goal: meow.ancient.client.navigation.baritone.api.pathing.goals.Goal = meow.ancient.client.navigation.baritone.api.pathing.goals.GoalStrictDirection(ctx.playerFeet(), ctx.player().direction)
            baritone.getCustomGoalProcess().setGoalAndPath(goal)
            logDirect(String.format("Goal: %s", goal.toString()))
        }
    }
    override fun tabComplete(label: String, args: IArgConsumer) = Stream.empty<String>()
    override fun getShortDesc() = "Set a goal to tunnel in your current direction"
    override fun getLongDesc(): List<String> = listOf("The tunnel command sets a goal that tells Baritone to mine completely straight in the direction that you're facing.", "", "Usage:", "> tunnel - No arguments, mines in a 1x2 radius.", "> tunnel <height> <width> <depth> - Tunnels in a user defined height, width and depth.")
}
