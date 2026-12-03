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

import meow.ancient.client.config.ClientStorage
import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeBlockPos
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeFile
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidStateException
import meow.ancient.client.navigation.baritone.utils.schematic.SchematicSystem
import org.apache.commons.io.FilenameUtils
import java.io.File
import java.util.StringJoiner
import java.util.stream.Stream

open class BuildCommand(baritone: IBaritone) : Command(baritone, "build") {
    private val schematicsDir = File(File(ClientStorage.root, "baritone"), "schematics")

    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        val file0 = args.getDatatypePost(RelativeFile.INSTANCE, schematicsDir).absoluteFile
        var file = file0
        if (FilenameUtils.getExtension(file.absolutePath).isEmpty()) {
            file = File(file.absolutePath + "." + Baritone.settings().schematicFallbackExtension.value)
        }
        if (!file.exists()) {
            if (file0.exists()) {
                throw CommandInvalidStateException(String.format(
                    "Cannot load %s because I do not know which schematic format" +
                        " that is. Please rename the file to include the correct" +
                        " file extension.", file))
            }
            throw CommandInvalidStateException("Cannot find $file")
        }
        if (!SchematicSystem.INSTANCE.getByFile(file).isPresent) {
            val formats = StringJoiner(", ")
            SchematicSystem.INSTANCE.getFileExtensions().forEach { formats.add(it) }
            throw CommandInvalidStateException(String.format(
                "Unsupported schematic format. Reckognized file extensions are: %s", formats))
        }
        val origin = ctx.playerFeet()
        val buildOrigin = if (args.hasAny()) {
            args.requireMax(3)
            args.getDatatypePost(RelativeBlockPos.INSTANCE, origin)
        } else {
            args.requireMax(0)
            origin
        }
        val success = baritone.getBuilderProcess().build(file.name, file, buildOrigin)
        if (!success) {
            throw CommandInvalidStateException("Couldn't load the schematic. Either your schematic is corrupt or this is a bug.")
        }
        logDirect(String.format("Successfully loaded schematic for building\nOrigin: %s", buildOrigin))
    }

    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> {
        if (args.hasExactlyOne()) {
            return RelativeFile.tabComplete(args, schematicsDir)
        } else if (args.has(2)) {
            args.get()
            return args.tabCompleteDatatype(RelativeBlockPos.INSTANCE)
        }
        return Stream.empty()
    }

    override fun getShortDesc(): String = "Build a schematic"

    override fun getLongDesc(): List<String> = listOf(
        "Build a schematic from a file.",
        "",
        "Usage:",
        "> build <filename> - Loads and builds '<filename>.schematic'",
        "> build <filename> <x> <y> <z> - Custom position"
    )
}
