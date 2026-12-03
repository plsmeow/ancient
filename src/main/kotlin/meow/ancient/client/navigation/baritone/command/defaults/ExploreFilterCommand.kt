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

import meow.ancient.client.config.ClientStorage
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

open class ExploreFilterCommand(baritone: IBaritone) : Command(baritone, "explorefilter") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMax(2)
        val file: File = args.getDatatypePost(RelativeFile.INSTANCE, File(ClientStorage.root, "baritone"))
        val invert = if (args.hasAny()) {
            if (args.getString().equals("invert", ignoreCase = true)) true
            else throw CommandInvalidTypeException(args.consumed(), "either \"invert\" or nothing")
        } else false
        try { baritone.getExploreProcess().applyJsonFilter(file.toPath().toAbsolutePath(), invert) }
        catch (e: NoSuchFileException) { throw CommandInvalidStateException("File not found") }
        catch (e: JsonSyntaxException) { throw CommandInvalidStateException("Invalid JSON syntax") }
        catch (e: Exception) { throw IllegalStateException(e) }
        logDirect(String.format("Explore filter applied. Inverted: %s", java.lang.Boolean.toString(invert)))
    }
    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = if (args.hasExactlyOne()) RelativeFile.tabComplete(args, File(ClientStorage.root, "baritone")) else Stream.empty()
    override fun getShortDesc() = "Explore chunks from a json"
    override fun getLongDesc(): List<String> = listOf("Apply an explore filter before using explore, which tells the explore process which chunks have been explored/not explored.", "", "The JSON file will follow this format: [{\"x\":0,\"z\":0},...]", "", "If 'invert' is specified, the chunks listed will be considered NOT explored, rather than explored.", "", "Usage:", "> explorefilter <path> [invert] - Load the JSON file referenced by the specified path. If invert is specified, it must be the literal word 'invert'.")
}
