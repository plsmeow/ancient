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
import meow.ancient.client.navigation.baritone.api.command.datatypes.BlockById
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.cache.CachedChunk
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.world.level.block.Block
import java.util.stream.Stream

open class FindCommand(baritone: IBaritone) : Command(baritone, "find") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMin(1)
        val toFind = ArrayList<Block>()
        while (args.hasAny()) toFind.add(args.getDatatypeFor(BlockById.INSTANCE))
        val origin: BetterBlockPos = ctx.playerFeet()
        val components = toFind.stream()
            .flatMap { block ->
                ctx.worldData().getCachedWorld().getLocationsOf(
                    BuiltInRegistries.BLOCK.getKey(block).path, Int.MAX_VALUE, origin.x, origin.z, 4
                ).stream()
            }
            .map { positionToComponent(BetterBlockPos(it)) }
            .toList()
        if (components.isNotEmpty()) components.forEach(this::logDirect) else logDirect("No positions known, are you sure the blocks are cached?")
    }
    private fun positionToComponent(pos: BetterBlockPos): Component {
        val positionText = String.format("%s %s %s", pos.x, pos.y, pos.z)
        val command = String.format("%sgoal %s", meow.ancient.client.navigation.baritone.api.command.IBaritoneChatControl.FORCE_COMMAND_PREFIX, positionText)
        val base = Component.literal(pos.toString())
        val hover = Component.literal("Click to set goal to this position")
        base.style = base.style.withColor(net.minecraft.ChatFormatting.GRAY).withInsertion(positionText).withClickEvent(net.minecraft.network.chat.ClickEvent.RunCommand(command)).withHoverEvent(net.minecraft.network.chat.HoverEvent.ShowText(hover))
        return base
    }
    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = TabCompleteHelper()
        .append(CachedChunk.BLOCKS_TO_KEEP_TRACK_OF.stream().map { BuiltInRegistries.BLOCK.getKey(it).toString() })
        .filterPrefixNamespaced(args.getString())
        .sortAlphabetically()
        .stream()
    override fun getShortDesc() = "Find positions of a certain block"
    override fun getLongDesc(): List<String> = listOf("The find command searches through Baritone's cache and attempts to find the location of the block.", "Tab completion will suggest only cached blocks and uncached blocks can not be found.", "", "Usage:", "> find <block> [...] - Try finding the listed blocks")
}
