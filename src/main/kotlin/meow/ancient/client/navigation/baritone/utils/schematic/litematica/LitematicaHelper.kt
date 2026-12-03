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

package meow.ancient.client.navigation.baritone.utils.schematic.litematica

import meow.ancient.client.navigation.baritone.api.schematic.CompositeSchematic
import meow.ancient.client.navigation.baritone.api.schematic.IStaticSchematic
import meow.ancient.client.navigation.baritone.api.utils.Pair
import meow.ancient.client.navigation.baritone.utils.schematic.StaticSchematic
import fi.dy.masa.litematica.Litematica
import fi.dy.masa.litematica.data.DataManager
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement
import fi.dy.masa.litematica.world.SchematicWorldHandler
import net.minecraft.core.Vec3i
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.state.BlockState
import java.util.Collections
import java.util.HashMap
import java.util.function.Supplier

class LitematicaHelper {
    companion object {
        @JvmStatic
        fun isLitematicaPresent(): Boolean {
            try {
                Class.forName(Litematica::class.java.name)
                return true
            } catch (ex: ClassNotFoundException) {
                return false
            } catch (ex: NoClassDefFoundError) {
                return false
            }
        }

        @JvmStatic
        fun hasLoadedSchematic(i: Int): Boolean = 0 <= i && i < DataManager.getSchematicPlacementManager().getAllSchematicsPlacements().size

        private fun getPlacement(i: Int): SchematicPlacement = DataManager.getSchematicPlacementManager().getAllSchematicsPlacements()[i]

        private fun transform(input: Vec3i, mirror: Mirror, rotation: Rotation): Vec3i {
            var x = input.x
            var z = input.z
            if (mirror == Mirror.LEFT_RIGHT) z = -z
            else if (mirror == Mirror.FRONT_BACK) x = -x
            return when (rotation) {
                Rotation.CLOCKWISE_90 -> Vec3i(-z, input.y, x)
                Rotation.CLOCKWISE_180 -> Vec3i(-x, input.y, -z)
                Rotation.COUNTERCLOCKWISE_90 -> Vec3i(z, input.y, -x)
                else -> Vec3i(x, input.y, z)
            }
        }

        @JvmStatic
        fun getSchematic(i: Int): Pair<IStaticSchematic, Vec3i> {
            val placement = getPlacement(i)
            var minX = Int.MAX_VALUE
            var minY = Int.MAX_VALUE
            var minZ = Int.MAX_VALUE
            val subRegions = HashMap<Vec3i, StaticSchematic>()
            val supplier = Supplier<Level> { SchematicWorldHandler.getSchematicWorld() }
            val schematicWorld = supplier.get()
            for (entry in placement.getEnabledRelativeSubRegionPlacements().entries) {
                val subPlacement = entry.value
                val pos = transform(subPlacement.getPos(), placement.getMirror(), placement.getRotation())
                var size: Vec3i = placement.getSchematic().getAreaSize(entry.key)
                size = transform(size, placement.getMirror(), placement.getRotation())
                size = transform(size, subPlacement.getMirror(), subPlacement.getRotation())
                val mx = Math.min(size.x + 1, 0)
                val my = Math.min(size.y + 1, 0)
                val mz = Math.min(size.z + 1, 0)
                minX = Math.min(minX, pos.x + mx)
                minY = Math.min(minY, pos.y + my)
                minZ = Math.min(minZ, pos.z + mz)
                val origin = placement.getOrigin().offset(pos).offset(mx, my, mz)
                val states = Array(Math.abs(size.x)) { Array(Math.abs(size.z)) { arrayOfNulls<BlockState>(Math.abs(size.y)) } }
                for (x in states.indices) {
                    for (z in states[x].indices) {
                        for (y in states[x][z].indices) {
                            states[x][z][y] = schematicWorld.getBlockState(origin.offset(x, y, z))
                        }
                    }
                }
                val schematic = StaticSchematic(states)
                subRegions[pos.offset(mx, my, mz)] = schematic
            }
            val composite = LitematicaPlacementSchematic(placement.getName())
            for (entry in subRegions.entries) {
                val pos = entry.key.offset(-minX, -minY, -minZ)
                composite.put(entry.value, pos.x, pos.y, pos.z)
            }
            return Pair(composite, placement.getOrigin().offset(minX, minY, minZ))
        }
    }

    private open class LitematicaPlacementSchematic(private val name: String) : CompositeSchematic(0, 0, 0), IStaticSchematic {
        override fun getDirect(x: Int, y: Int, z: Int): BlockState? {
            if (inSchematic(x, y, z, null)) return desiredState(x, y, z, null, Collections.emptyList())
            return null
        }
        override fun toString(): String = name
    }
}
