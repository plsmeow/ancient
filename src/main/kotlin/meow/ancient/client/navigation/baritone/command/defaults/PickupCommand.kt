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
import meow.ancient.client.navigation.baritone.api.command.datatypes.ItemById
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMeta
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMetaLookup
import meow.ancient.client.navigation.baritone.cache.CachedChunk
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Block
import java.util.stream.Stream

open class PickupCommand(baritone: IBaritone) : Command(baritone, "pickup") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        val collecting = HashSet<Item>()
        while (args.hasAny()) collecting.add(args.getDatatypeFor(ItemById.INSTANCE))
        if (collecting.isEmpty()) {
            baritone.getFollowProcess().pickup { true }
            logDirect("Picking up all items")
        } else {
            baritone.getFollowProcess().pickup { stack -> collecting.contains(stack.item) }
            logDirect("Picking up these items:")
            collecting.stream().map(BuiltInRegistries.ITEM::getKey).map(Identifier::toString).forEach(this::logDirect)
        }
    }
    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> {
        while (args.has(2)) {
            if (args.peekDatatypeOrNull(ItemById.INSTANCE) == null) return Stream.empty()
            args.get()
        }
        return args.tabCompleteDatatype(ItemById.INSTANCE)
    }
    override fun getShortDesc() = "Pickup items"
    override fun getLongDesc(): List<String> = listOf("Usage:", "> pickup - Pickup anything", "> pickup <item1> <item2> <...> - Pickup certain items")
}
