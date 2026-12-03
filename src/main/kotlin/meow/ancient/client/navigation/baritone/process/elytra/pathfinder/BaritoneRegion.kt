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

import meow.ancient.client.navigation.baritone.cache.CachedChunk
import meow.ancient.client.navigation.baritone.cache.CachedRegion
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.zip.GZIPInputStream

class BaritoneRegion private constructor() {
    fun interface ChunkSink {
        fun accept(chunkX: Int, chunkZ: Int, chunk: Chunk)
    }
    companion object {
        @JvmStatic fun regionFile(dir: String, regionX: Int, regionZ: Int): Path = Paths.get(dir, "r.$regionX.$regionZ.bcr")
        @JvmStatic fun load(dir: String, regionX: Int, regionZ: Int, expectedHeight: Int, sink: ChunkSink): Boolean {
            val file = regionFile(dir, regionX, regionZ)
            if (!Files.isRegularFile(file)) return false
            try {
                return GZIPInputStream(Files.newInputStream(file), 1 shl 16).use { parse(it, regionX, regionZ, expectedHeight, sink) }
            } catch (e: IOException) {
                System.err.println("[nether-pathfinder] exception thrown parsing region $regionX,$regionZ: $e")
            } catch (e: RuntimeException) {
                System.err.println("[nether-pathfinder] exception thrown parsing region $regionX,$regionZ: $e")
            }
            return false
        }
        @JvmStatic @Throws(IOException::class)
        fun parse(raw: InputStream, regionX: Int, regionZ: Int, expectedHeight: Int, sink: ChunkSink): Boolean {
            val input = DataInputStream(raw)
            if (!CachedRegion.matchesHeight(input, expectedHeight)) return false
            val data = ByteArray(CachedChunk.sizeInBytes(CachedChunk.size(expectedHeight)))
            val decoded = arrayOfNulls<Chunk>(32 * 32)
            for (i in decoded.indices) {
                when (input.readUnsignedByte()) {
                    0 -> Unit
                    1 -> {
                        input.readFully(data)
                        decoded[i] = parseChunk(expectedHeight, data)
                    }
                    else -> throw IOException("Malformed chunk presence marker")
                }
            }
            for (i in decoded.indices) {
                val chunk = decoded[i] ?: continue
                sink.accept((i shr 5) + 32 * regionX, (i and 31) + 32 * regionZ, chunk)
            }
            return true
        }
        @JvmStatic private fun get2Bits(i: Int, data: ByteArray): Int = (data[i / 8].toInt() shr (i % 8)) and 0b11
        @JvmStatic private fun parseChunk(height: Int, data: ByteArray): Chunk {
            val chunk = Chunk(height)
            for (y in 0 until height) for (z in 0 until 16) for (x in 0 until 16) {
                if (get2Bits(CachedChunk.getPositionIndex(x, y, z), data) != 0) chunk.setBlock(x, y, z, true)
            }
            return chunk
        }
    }
}
