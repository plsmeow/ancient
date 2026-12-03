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
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import java.util.stream.Stream

open class RenderCommand(baritone: IBaritone) : Command(baritone, "render") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMax(0)
        val origin: BetterBlockPos = ctx.playerFeet()
        val renderDistance = (ctx.minecraft().options.renderDistance().get() + 1) * 16
        ctx.minecraft().levelExtractor.setBlocksDirty(origin.x - renderDistance, ctx.world().getMinY(), origin.z - renderDistance,
            origin.x + renderDistance, ctx.world().getMaxY(), origin.z + renderDistance)
        logDirect("Done")
    }
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = Stream.empty()
    override fun getShortDesc() = "Fix glitched chunks"
    override fun getLongDesc(): kotlin.collections.List<String> = listOf("The render command fixes glitched chunk rendering without having to reload all of them.", "", "Usage:", "> render")
}
