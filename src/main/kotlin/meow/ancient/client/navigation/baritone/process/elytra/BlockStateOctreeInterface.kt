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

package meow.ancient.client.navigation.baritone.process.elytra

import meow.ancient.client.navigation.baritone.process.elytra.pathfinder.Chunk

class BlockStateOctreeInterface(private val context: NetherPathfinderContext) {
    private val pathfinder = context.context
    private val minY = context.minY
    private val height = context.effectiveHeight
    @JvmField var chunk: Chunk? = null
    private var prevChunkX = Int.MAX_VALUE
    private var prevChunkZ = Int.MAX_VALUE
    fun get0(x: Int, y: Int, z: Int): Boolean {
        val adjustedY = y - minY
        if (adjustedY < 0 || adjustedY >= height) return false
        val chunkX = x shr 4
        val chunkZ = z shr 4
        if ((chunk == null) or (((chunkX xor prevChunkX) or (chunkZ xor prevChunkZ)) != 0)) {
            prevChunkX = chunkX
            prevChunkZ = chunkZ
            chunk = pathfinder.getChunkOrDefault(chunkX, chunkZ, true)
        }
        return chunk!!.isSolid(x and 0xF, adjustedY, z and 0xF)
    }
}
