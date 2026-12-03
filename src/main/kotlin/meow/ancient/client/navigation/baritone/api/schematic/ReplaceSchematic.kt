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

package meow.ancient.client.navigation.baritone.api.schematic

import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMetaLookup
import net.minecraft.world.level.block.state.BlockState

open class ReplaceSchematic(schematic: ISchematic, private val filter: BlockOptionalMetaLookup) : MaskSchematic(schematic) {
    private val cache = Array(widthX()) { Array(heightY()) { arrayOfNulls<Boolean>(lengthZ()) } }
    override fun reset() {
        var x = 0
        while (x < cache.size) {
            var y = 0
            while (y < cache[0].size) {
                var z = 0
                while (z < cache[0][0].size) { cache[x][y][z] = null; z++ }
                y++
            }
            x++
        }
    }
    override fun partOfMask(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean {
        val column = cache[x][y]
        return column[z] ?: (currentState != null && filter.has(currentState)).also { column[z] = it }
    }
}
