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

package meow.ancient.client.navigation.baritone.api.command.datatypes

import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.utils.Helper
import net.minecraft.client.Minecraft
import java.io.File
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.FileSystems
import java.nio.file.InvalidPathException
import java.util.Arrays
import java.util.Locale
import java.util.stream.Stream

enum class RelativeFile : IDatatypePost<File, File> {
    INSTANCE;

    @Throws(CommandException::class)
    override fun apply(ctx: IDatatypeContext, original: File?): File {
        val base = original ?: File("./")
        val path = try {
            FileSystems.getDefault().getPath(ctx.getConsumer().getString())
        } catch (e: InvalidPathException) {
            throw IllegalArgumentException("invalid path")
        }
        return getCanonicalFileUnchecked(base.toPath().resolve(path).toFile())
    }

    override fun tabComplete(ctx: IDatatypeContext): Stream<String> = Stream.empty()

    companion object {
        @JvmStatic
        private fun getCanonicalFileUnchecked(file: File): File {
            try {
                return file.canonicalFile
            } catch (e: IOException) {
                throw UncheckedIOException(e)
            }
        }

        @JvmStatic
        @Throws(CommandException::class)
        fun tabComplete(consumer: IArgConsumer, base0: File): Stream<String> {
            val base = getCanonicalFileUnchecked(base0)
            val currentPathStringThing = consumer.getString()
            val currentPath = FileSystems.getDefault().getPath(currentPathStringThing)
            val basePath = if (currentPath.isAbsolute) currentPath.root else base.toPath()
            val useParent = currentPathStringThing.isNotEmpty() && !currentPathStringThing.endsWith(File.separator)
            val currentFile = if (currentPath.isAbsolute) currentPath.toFile() else File(base, currentPathStringThing)
            val directory = if (useParent) currentFile.parentFile ?: base else currentFile
            val files = getCanonicalFileUnchecked(directory).listFiles() ?: return Stream.empty()
            return Arrays.stream(files)
                .map { f -> (if (currentPath.isAbsolute) f.toString() else basePath.relativize(f.toPath()).toString()) +
                    (if (f.isDirectory) File.separator else "") }
                .filter { it.lowercase(Locale.US).startsWith(currentPathStringThing.lowercase(Locale.US)) }
                .filter { !it.contains(" ") }
        }

        @JvmStatic
        @Deprecated("Deprecated in Java")
        fun gameDir(): File = gameDir(Minecraft.getInstance())

        @JvmStatic
        fun gameDir(mc: Minecraft): File {
            val gameDir = mc.gameDirectory.absoluteFile
            if (gameDir.name == ".") return gameDir.parentFile
            return gameDir
        }
    }
}
