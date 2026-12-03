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
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidStateException
import java.util.stream.Stream

open class VersionCommand(baritone: IBaritone) : Command(baritone, "version") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMax(0)
        val version = javaClass.`package`.implementationVersion
        if (version == null) throw CommandInvalidStateException("Null version (this is normal in a dev environment)")
        else logDirect("You are running Ancient navigation v$version")
    }
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = Stream.empty()
    override fun getShortDesc() = "View the Baritone version"
    override fun getLongDesc(): kotlin.collections.List<String> = listOf("The version command prints the version of Baritone you're currently running.", "", "Usage:", "> version - View version information, if present")
}
