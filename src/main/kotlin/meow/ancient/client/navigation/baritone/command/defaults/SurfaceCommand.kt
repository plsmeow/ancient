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
import java.util.Arrays
import java.util.stream.Stream

open class SurfaceCommand protected constructor(baritone: IBaritone) : Command(baritone, "surface", "top") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        val playerPos = ctx.playerFeet()
        val surfaceLevel = ctx.world().seaLevel
        val worldHeight = ctx.world().height
        if (playerPos.y > surfaceLevel && ctx.world().getBlockState(playerPos.above()).block is net.minecraft.world.level.block.AirBlock) { logDirect("Already at surface"); return }
        val startingYPos = maxOf(playerPos.y, surfaceLevel)
        for (y in startingYPos until worldHeight) {
            val pos = meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos(playerPos.x, y, playerPos.z)
            if (ctx.world().getBlockState(pos).block !is net.minecraft.world.level.block.AirBlock && pos.y > playerPos.y) {
                val goal: meow.ancient.client.navigation.baritone.api.pathing.goals.Goal = meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock(pos.above())
                logDirect(String.format("Going to: %s", goal.toString())); baritone.getCustomGoalProcess().setGoalAndPath(goal); return
            }
        }
        logDirect("No higher location found")
    }
    override fun tabComplete(label: String, args: IArgConsumer) = Stream.empty<String>()
    override fun getShortDesc() = "Used to get out of caves, mines, ..."
    override fun getLongDesc(): List<String> = Arrays.asList("The surface/top command tells Baritone to head towards the closest surface-like area.", "", "This can be the surface or the highest available air space, depending on circumstances.", "", "Usage:", "> surface - Used to get out of caves, mines, ...", "> top - Used to get out of caves, mines, ...")

    companion object {
        internal fun create(baritone: IBaritone): SurfaceCommand = SurfaceCommand(baritone)
    }
}
