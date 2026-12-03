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

package meow.ancient.client.navigation.baritone.utils.schematic

import meow.ancient.client.navigation.baritone.api.command.registry.Registry
import meow.ancient.client.navigation.baritone.api.schematic.ISchematicSystem
import meow.ancient.client.navigation.baritone.api.schematic.format.ISchematicFormat
import meow.ancient.client.navigation.baritone.utils.schematic.format.DefaultSchematicFormats
import java.io.File
import java.util.Arrays
import java.util.Optional

enum class SchematicSystem : ISchematicSystem {
    INSTANCE;

    private val registry = Registry<ISchematicFormat>()

    init {
        Arrays.stream(DefaultSchematicFormats.values()).forEach(registry::register)
    }

    override fun getRegistry(): Registry<ISchematicFormat> = registry
    override fun getByFile(file: File): Optional<ISchematicFormat> = registry.stream().filter { it.isFileType(file) }.findFirst()
    override fun getFileExtensions(): List<String> = registry.stream().map(ISchematicFormat::getFileExtensions).flatMap { it.stream() }.toList()
}
