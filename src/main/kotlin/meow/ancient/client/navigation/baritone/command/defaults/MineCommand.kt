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

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.datatypes.ForBlockOptionalMeta
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMeta
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMetaLookup
import java.util.stream.Stream

open class MineCommand(baritone: IBaritone) : Command(baritone, "mine") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        val quantity = args.getAsOrDefault(Int::class.javaObjectType, 0)!!
        args.requireMin(1)
        val blocks = ArrayList<BlockOptionalMeta>()
        while (args.hasAny()) blocks.add(args.getDatatypeFor(ForBlockOptionalMeta.INSTANCE))
        BaritoneAPI.getProvider().getWorldScanner().repack(ctx)
        logDirect(String.format("Mining %s", blocks.toString()))
        baritone.getMineProcess().mine(quantity, BlockOptionalMetaLookup(blocks, Baritone.settings().mineDropsConsiderSilkTouch.value))
    }
    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> {
        args.getAsOrDefault(Int::class.javaObjectType, 0)
        while (args.has(2)) args.getDatatypeFor(ForBlockOptionalMeta.INSTANCE)
        return args.tabCompleteDatatype(ForBlockOptionalMeta.INSTANCE)
    }
    override fun getShortDesc() = "Mine some blocks"
    override fun getLongDesc(): List<String> = listOf("The mine command allows you to tell Baritone to search for and mine individual blocks.", "", "The specified blocks can be ores, or any other block.", "", "Also see the legitMine settings (see #set l legitMine).", "", "Usage:", "> mine <blocks...> - Mine blocks.", "> mine <n> <blocks...> - Mine blocks until you have n of their drops.", "", "Examples:", "> mine diamond_ore deepslate_diamond_ore - Mines all diamonds it can find.", "> mine 64 diamond_ore - Mines diamond ore until you have 5 diamonds.")
}
