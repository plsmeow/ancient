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

package meow.ancient.client.navigation.baritone.process.elytra.pathfinder

import net.minecraft.core.BlockPos

class NodePos(@JvmField val size: Size, x: Int, y: Int, z: Int) {
    private val x = x shr size.shift()
    private val y = y shr size.shift()
    private val z = z shr size.shift()
    fun minX(): Int = x shl size.shift()
    fun minY(): Int = y shl size.shift()
    fun minZ(): Int = z shl size.shift()
    fun absolutePosCenter(height: Int): BlockPos {
        val half = size.width() / 2
        return BlockPos(minX() + half, minOf(minY() + half, height - 1), minZ() + half)
    }
    fun centerDistSqr(pos: BlockPos): Double {
        val half = size.width() / 2
        val dx = (minX() + half - pos.getX()).toDouble()
        val dy = (minY() + half - pos.getY()).toDouble()
        val dz = (minZ() + half - pos.getZ()).toDouble()
        return dx * dx + dy * dy + dz * dz
    }
    override fun equals(other: Any?): Boolean {
        if (other !is NodePos) return false
        return other.size === size && other.x == x && other.y == y && other.z == z
    }
    override fun hashCode(): Int {
        var hash = 3241L
        hash = 6406146L * hash + size.ordinal
        hash = 3457689L * hash + x
        hash = 8734625L * hash + y
        hash = 2873465L * hash + z
        return (hash xor (hash ushr 32)).toInt()
    }
}
