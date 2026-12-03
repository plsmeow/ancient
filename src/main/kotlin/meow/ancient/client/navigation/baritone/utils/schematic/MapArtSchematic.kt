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

import meow.ancient.client.navigation.baritone.api.schematic.IStaticSchematic
import meow.ancient.client.navigation.baritone.api.schematic.MaskSchematic
import net.minecraft.world.level.block.AirBlock
import net.minecraft.world.level.block.state.BlockState
import java.util.OptionalInt
import java.util.function.Predicate

open class MapArtSchematic(schematic: IStaticSchematic) : MaskSchematic(schematic) {
    private val heightMap: Array<IntArray> = generateHeightMap(schematic)

    override fun partOfMask(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean = y >= heightMap[x][z]

    companion object {
        private fun generateHeightMap(schematic: IStaticSchematic): Array<IntArray> {
            val heightMap = Array(schematic.widthX()) { IntArray(schematic.lengthZ()) }
            var missingColumns = 0
            for (x in 0 until schematic.widthX()) {
                for (z in 0 until schematic.lengthZ()) {
                    val column = schematic.getColumn(x, z)
                    val lowestBlockY = lastIndexMatching(column) { state -> state!!.block !is AirBlock }
                    if (lowestBlockY.isPresent) {
                        heightMap[x][z] = lowestBlockY.asInt
                    } else {
                        missingColumns++
                        heightMap[x][z] = Int.MAX_VALUE
                    }
                }
            }
            if (missingColumns != 0) {
                println("$missingColumns columns had no block despite being in a map art, letting them be whatever")
            }
            return heightMap
        }

        private fun <T> lastIndexMatching(arr: Array<T>, predicate: Predicate<in T>): OptionalInt {
            for (y in arr.size - 1 downTo 0) {
                if (predicate.test(arr[y])) return OptionalInt.of(y)
            }
            return OptionalInt.empty()
        }
    }
}
