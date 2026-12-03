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

package meow.ancient.client.navigation.baritone.utils.schematic.format

import meow.ancient.client.navigation.baritone.api.schematic.IStaticSchematic
import meow.ancient.client.navigation.baritone.api.schematic.format.ISchematicFormat
import meow.ancient.client.navigation.baritone.utils.schematic.format.defaults.LitematicaSchematic
import meow.ancient.client.navigation.baritone.utils.schematic.format.defaults.MCEditSchematic
import meow.ancient.client.navigation.baritone.utils.schematic.format.defaults.SpongeSchematic
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import org.apache.commons.io.FilenameUtils
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Collections

enum class DefaultSchematicFormats(private val extension: String) : ISchematicFormat {
    MCEDIT("schematic") {
        @Throws(IOException::class)
        override fun parse(input: InputStream): IStaticSchematic = MCEditSchematic(NbtIo.readCompressed(input, NbtAccounter.unlimitedHeap()))
    },
    SPONGE("schem") {
        @Throws(IOException::class)
        override fun parse(input: InputStream): IStaticSchematic {
            val nbt = NbtIo.readCompressed(input, NbtAccounter.unlimitedHeap())
            return when (nbt.getInt("Version").orElse(-1)) {
                1, 2 -> SpongeSchematic(nbt)
                else -> throw UnsupportedOperationException("Unsupported Version of a Sponge Schematic")
            }
        }
    },
    LITEMATICA("litematic") {
        @Throws(IOException::class)
        override fun parse(input: InputStream): IStaticSchematic {
            val nbt = NbtIo.readCompressed(input, NbtAccounter.unlimitedHeap())
            return when (nbt.getInt("Version").orElse(-1)) {
                4, 5, 6 -> throw UnsupportedOperationException("This litematic Version is too old.")
                7 -> LitematicaSchematic(nbt)
                else -> throw UnsupportedOperationException("Unsuported Version of a Litematica Schematic")
            }
        }
    };

    override fun isFileType(file: File): Boolean = extension.equals(FilenameUtils.getExtension(file.absolutePath), ignoreCase = true)
    override fun getFileExtensions(): List<String> = Collections.singletonList(extension)
}
