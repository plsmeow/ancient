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

class SphereMask(widthX: Int, heightY: Int, lengthZ: Int, private val filled: Boolean) : AbstractMask(widthX, heightY, lengthZ), StaticMask {
    private val centerX = widthX / 2.0
    private val centerY = heightY / 2.0
    private val centerZ = lengthZ / 2.0
    private val radiusSqX = centerX * centerX
    private val radiusSqY = centerY * centerY
    private val radiusSqZ = centerZ * centerZ
    override fun partOfMask(x: Int, y: Int, z: Int): Boolean {
        val dx = Math.abs((x + 0.5) - centerX)
        val dy = Math.abs((y + 0.5) - centerY)
        val dz = Math.abs((z + 0.5) - centerZ)
        if (outside(dx, dy, dz)) return false
        return filled || outside(dx + 1, dy, dz) || outside(dx, dy + 1, dz) || outside(dx, dy, dz + 1)
    }
    private fun outside(dx: Double, dy: Double, dz: Double): Boolean = dx * dx / radiusSqX + dy * dy / radiusSqY + dz * dz / radiusSqZ > 1
}
