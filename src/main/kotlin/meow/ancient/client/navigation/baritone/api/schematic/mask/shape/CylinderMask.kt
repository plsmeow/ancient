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

package meow.ancient.client.navigation.baritone.api.schematic.mask.shape

import meow.ancient.client.navigation.baritone.api.schematic.mask.AbstractMask
import meow.ancient.client.navigation.baritone.api.schematic.mask.StaticMask
import net.minecraft.core.Direction

class CylinderMask(widthX: Int, heightY: Int, lengthZ: Int, private val filled: Boolean, private val alignment: Direction.Axis) : AbstractMask(widthX, heightY, lengthZ), StaticMask {
    private val centerA = getA(widthX, heightY, alignment) / 2.0
    private val centerB = getB(heightY, lengthZ, alignment) / 2.0
    private val radiusSqA = (centerA - 1) * (centerA - 1)
    private val radiusSqB = (centerB - 1) * (centerB - 1)
    override fun partOfMask(x: Int, y: Int, z: Int): Boolean {
        val da = Math.abs((getA(x, y, alignment) + 0.5) - centerA)
        val db = Math.abs((getB(y, z, alignment) + 0.5) - centerB)
        if (outside(da, db)) return false
        return filled || outside(da + 1, db) || outside(da, db + 1)
    }
    private fun outside(da: Double, db: Double): Boolean = da * da / radiusSqA + db * db / radiusSqB > 1
    companion object {
        private fun getA(x: Int, y: Int, alignment: Direction.Axis): Int = if (alignment === Direction.Axis.X) y else x
        private fun getB(y: Int, z: Int, alignment: Direction.Axis): Int = if (alignment === Direction.Axis.Z) y else z
    }
}
