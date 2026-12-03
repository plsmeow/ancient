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

package meow.ancient.client.navigation.baritone.utils.schematic.schematica

import meow.ancient.client.navigation.baritone.api.schematic.IStaticSchematic
import meow.ancient.client.navigation.baritone.api.utils.Pair
import com.github.lunatrius.schematica.Schematica
import com.github.lunatrius.schematica.proxy.ClientProxy
import net.minecraft.core.BlockPos
import java.util.Optional

enum class SchematicaHelper {
    ;

    companion object {
        @JvmStatic
        fun isSchematicaPresent(): Boolean {
            try {
                Class.forName(Schematica::class.java.name)
                return true
            } catch (ex: ClassNotFoundException) {
                return false
            } catch (ex: NoClassDefFoundError) {
                return false
            }
        }

        @JvmStatic
        fun getOpenSchematic(): Optional<Pair<IStaticSchematic, BlockPos>> = Optional.ofNullable(ClientProxy.schematic)
            .map { world -> Pair<IStaticSchematic, BlockPos>(SchematicAdapter(world), world.position) }
    }
}
