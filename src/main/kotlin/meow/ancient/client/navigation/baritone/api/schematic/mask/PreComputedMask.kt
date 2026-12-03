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

package meow.ancient.client.navigation.baritone.api.schematic.mask

internal class PreComputedMask(mask: StaticMask) : AbstractMask(mask.widthX(), mask.heightY(), mask.lengthZ()), StaticMask {
    private val mask: Array<Array<BooleanArray>> = Array(heightY()) { Array(lengthZ()) { BooleanArray(widthX()) } }
    init {
        var y = 0
        while (y < heightY()) {
            var z = 0
            while (z < lengthZ()) {
                var x = 0
                while (x < widthX()) { this.mask[y][z][x] = mask.partOfMask(x, y, z); x++ }
                z++
            }
            y++
        }
    }
    override fun partOfMask(x: Int, y: Int, z: Int): Boolean = mask[y][z][x]
}
