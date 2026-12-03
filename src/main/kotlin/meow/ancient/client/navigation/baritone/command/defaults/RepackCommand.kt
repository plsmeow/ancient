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

import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import java.util.stream.Stream

open class RepackCommand(baritone: IBaritone) : Command(baritone, "repack", "rescan") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMax(0)
        logDirect("Queued ${BaritoneAPI.getProvider().getWorldScanner().repack(ctx)} chunks for repacking")
    }
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = Stream.empty()
    override fun getShortDesc() = "Re-cache chunks"
    override fun getLongDesc(): kotlin.collections.List<String> = listOf("Repack chunks around you. This basically re-caches them.", "", "Usage:", "> repack - Repack chunks.")
}
