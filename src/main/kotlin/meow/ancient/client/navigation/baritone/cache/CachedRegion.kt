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

package meow.ancient.client.navigation.baritone.cache

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.cache.ICachedRegion
import meow.ancient.client.navigation.baritone.api.utils.BlockUtils
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.dimension.DimensionType
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.ArrayList
import java.util.BitSet
import java.util.HashMap
import java.util.Map
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * @author Brady
 * @since 8/3/2018
 */
class CachedRegion internal constructor(
    x: Int,
    z: Int,
    private val dimension: DimensionType,
    private val dimensionId: ResourceKey<Level>
) : ICachedRegion {
    private var chunks = Array(32) { arrayOfNulls<CachedChunk>(32) }
    private val height = dimension.height().coerceAtLeast(1)
    private val legacyFormat = when (dimensionId) {
        Level.NETHER -> dimension.minY() == 0 && (height == 128 || height == 256)
        Level.OVERWORLD -> dimension.minY() == -64 && height == 384
        Level.END -> dimension.minY() == 0 && height == 256
        else -> false
    }
    private val x: Int = x
    private val z: Int = z
    private var hasUnsavedChanges = false

    override fun getBlock(blockX: Int, y: Int, blockZ: Int): BlockState? {
        val adjY = y - dimension.minY()
        if (adjY < 0 || adjY >= height) return null
        val chunk = chunks[blockX shr 4][blockZ shr 4]
        if (chunk != null) {
            return chunk.getBlock(blockX and 15, adjY, blockZ and 15, dimension, dimensionId)
        }
        return null
    }

    override fun isCached(blockX: Int, blockZ: Int): Boolean = chunks[blockX shr 4][blockZ shr 4] != null

    fun getLocationsOf(block: String): ArrayList<BlockPos> {
        val res = ArrayList<BlockPos>()
        for (chunkX in 0 until 32) {
            for (chunkZ in 0 until 32) {
                if (chunks[chunkX][chunkZ] == null) {
                    continue
                }
                val locs = chunks[chunkX][chunkZ]!!.getAbsoluteBlocks(block)
                if (locs != null) {
                    res.addAll(locs)
                }
            }
        }
        return res
    }


    @Synchronized
    fun updateCachedChunk(chunkX: Int, chunkZ: Int, chunk: CachedChunk) {
        chunks[chunkX][chunkZ] = chunk
        hasUnsavedChanges = true
    }

    @Synchronized
    fun save(directory: String) {
        if (!hasUnsavedChanges) {
            return
        }
        removeExpired()
        try {
            val path = Paths.get(directory)
            if (!Files.exists(path)) {
                Files.createDirectories(path)
            }
            System.out.println("Saving region $x,$z to disk $path")
            val regionFile = getRegionFile(path, x, z)
            val tempFile = regionFile.resolveSibling(regionFile.fileName.toString() + ".tmp")
            FileOutputStream(tempFile.toFile()).use { fileOut ->
                GZIPOutputStream(fileOut, 16384).use { gzipOut ->
                    DataOutputStream(BufferedOutputStream(gzipOut, 65536)).use { out ->
                        if (legacyFormat) {
                            out.writeInt(CACHED_REGION_MAGIC)
                        } else {
                            out.writeInt(HEIGHT_REGION_MAGIC)
                            out.writeInt(height)
                        }
                        for (chunkX in 0 until 32) {
                            for (chunkZ in 0 until 32) {
                                val chunk = chunks[chunkX][chunkZ]
                                if (chunk == null) {
                                    out.write(CHUNK_NOT_PRESENT.toInt())
                                } else {
                                    out.write(CHUNK_PRESENT.toInt())
                                    val chunkBytes = chunk.toByteArray()
                                    out.write(chunkBytes)
                                    out.write(ByteArray(chunk.sizeInBytes - chunkBytes.size))
                                }
                            }
                        }
                        for (chunkX in 0 until 32) {
                            for (chunkZ in 0 until 32) {
                                val chunk = chunks[chunkX][chunkZ]
                                if (chunk != null) {
                                    for (i in 0 until 256) {
                                        out.writeUTF(BlockUtils.blockToString(chunk.getOverview()[i].getBlock()))
                                    }
                                }
                            }
                        }
                        for (chunkX in 0 until 32) {
                            for (chunkZ in 0 until 32) {
                                val chunk = chunks[chunkX][chunkZ]
                                if (chunk != null) {
                                    val locs = chunk.getRelativeBlocks()
                                    out.writeShort(locs.entries.size)
                                    for ((key, positions) in locs.entries) {
                                        out.writeUTF(key)
                                        out.writeShort(positions.size)
                                        for (pos in positions) {
                                            out.writeByte((pos.getZ() shl 4 or pos.getX()).toByte().toInt())
                                            out.writeInt(pos.getY() - dimension.minY())
                                        }
                                    }
                                }
                            }
                        }
                        for (chunkX in 0 until 32) {
                            for (chunkZ in 0 until 32) {
                                val chunk = chunks[chunkX][chunkZ]
                                if (chunk != null) {
                                    out.writeLong(chunk.cacheTimestamp)
                                }
                            }
                        }
                    }
                }
            }
            CacheFiles.moveIntoPlace(tempFile, regionFile)
            hasUnsavedChanges = false
            System.out.println("Saved region successfully")
        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }

    @Synchronized
    fun load(directory: String) {
        try {
            val path = Paths.get(directory)
            if (!Files.exists(path)) {
                Files.createDirectories(path)
            }

            val regionFile = getRegionFile(path, x, z)
            if (!Files.exists(regionFile)) {
                return
            }

            System.out.println("Loading region $x,$z from disk $path")
            val start = System.nanoTime() / 1000000L
            FileInputStream(regionFile.toFile()).use { fileIn ->
                GZIPInputStream(fileIn, 32768).use { gzipIn ->
                    DataInputStream(BufferedInputStream(gzipIn, 65536)).use { input ->
                        if (!matchesHeight(input, height)) {
                            chunks = Array(32) { arrayOfNulls<CachedChunk>(32) }
                            return
                        }
                        val present = Array(32) { BooleanArray(32) }
                        val bitSets = Array(32) { arrayOfNulls<BitSet>(32) }
                        @Suppress("UNCHECKED_CAST")
                        val location = Array(32) { arrayOfNulls<MutableMap<String, MutableList<BlockPos>>>(32) }
                        val overview = Array(32) { arrayOfNulls<Array<BlockState>>(32) }
                        val cacheTimestamp = Array(32) { LongArray(32) }
                        for (chunkX in 0 until 32) {
                            for (chunkZ in 0 until 32) {
                                when (input.read()) {
                                    CHUNK_PRESENT.toInt() -> {
                                        val bytes = ByteArray(CachedChunk.sizeInBytes(CachedChunk.size(height)))
                                        input.readFully(bytes)
                                        bitSets[chunkX][chunkZ] = BitSet.valueOf(bytes)
                                        location[chunkX][chunkZ] = HashMap()
                                        @Suppress("UNCHECKED_CAST")
                                        overview[chunkX][chunkZ] = arrayOfNulls<BlockState>(256) as Array<BlockState>
                                        present[chunkX][chunkZ] = true
                                    }
                                    CHUNK_NOT_PRESENT.toInt() -> Unit
                                    else -> throw IOException("Malformed stream")
                                }
                            }
                        }
                        for (chunkX in 0 until 32) {
                            for (chunkZ in 0 until 32) {
                                if (present[chunkX][chunkZ]) {
                                    val chunkOverview = overview[chunkX][chunkZ]!!
                                    for (i in 0 until 256) {
                                        chunkOverview[i] = BlockUtils.stringToBlockRequired(input.readUTF()).defaultBlockState()
                                    }
                                }
                            }
                        }
                        for (chunkX in 0 until 32) {
                            for (chunkZ in 0 until 32) {
                                if (present[chunkX][chunkZ]) {
                                    var numSpecialBlockTypes = input.readShort().toInt() and 0xffff
                                    for (i in 0 until numSpecialBlockTypes) {
                                        val blockName = input.readUTF()
                                        BlockUtils.stringToBlockRequired(blockName)
                                        val locs = ArrayList<BlockPos>()
                                        location[chunkX][chunkZ]!!.put(blockName, locs)
                                        var numLocations = input.readShort().toInt() and 0xffff
                                        if (numLocations == 0) {
                                            numLocations = 65536
                                        }
                                        for (j in 0 until numLocations) {
                                            val xz = input.readByte().toInt()
                                            val X = xz and 0x0f
                                            val Z = (xz ushr 4) and 0x0f
                                            val Y = input.readInt()
                                            locs.add(BlockPos(X, Y + dimension.minY(), Z))
                                        }
                                    }
                                }
                            }
                        }
                        for (chunkX in 0 until 32) {
                            for (chunkZ in 0 until 32) {
                                if (present[chunkX][chunkZ]) {
                                    cacheTimestamp[chunkX][chunkZ] = input.readLong()
                                }
                            }
                        }
                        val decoded = Array(32) { arrayOfNulls<CachedChunk>(32) }
                        for (chunkX in 0 until 32) {
                            for (chunkZ in 0 until 32) {
                                if (present[chunkX][chunkZ]) {
                                    val chunkXCoordinate = chunkX + 32 * x
                                    val chunkZCoordinate = chunkZ + 32 * z
                                    @Suppress("UNCHECKED_CAST")
                                    decoded[chunkX][chunkZ] = CachedChunk(
                                        chunkXCoordinate,
                                        chunkZCoordinate,
                                        height,
                                        bitSets[chunkX][chunkZ]!!,
                                        overview[chunkX][chunkZ]!!,
                                        location[chunkX][chunkZ]!!,
                                        cacheTimestamp[chunkX][chunkZ]
                                    )
                                }
                            }
                        }
                        chunks = decoded
                    }
                }
            }
            removeExpired()
            hasUnsavedChanges = false
            val end = System.nanoTime() / 1000000L
            System.out.println("Loaded region successfully in ${end - start}ms")
        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }

    @Synchronized
    fun removeExpired() {
        val expiry = Baritone.settings().cachedChunksExpirySeconds.value
        if (expiry < 0) {
            return
        }
        val now = System.currentTimeMillis()
        val oldestAcceptableAge = now - expiry * 1000L
        for (chunkX in 0 until 32) {
            for (chunkZ in 0 until 32) {
                val chunk = chunks[chunkX][chunkZ]
                if (chunk != null && chunk.cacheTimestamp < oldestAcceptableAge) {
                    System.out.println("Removing chunk ${chunkX + 32 * x},${chunkZ + 32 * z} because it was cached ${(now - chunk.cacheTimestamp) / 1000L} seconds ago, and max age is $expiry")
                    chunks[chunkX][chunkZ] = null
                }
            }
        }
    }

    @Synchronized
    fun mostRecentlyModified(): CachedChunk? {
        var recent: CachedChunk? = null
        for (chunkX in 0 until 32) {
            for (chunkZ in 0 until 32) {
                val chunk = chunks[chunkX][chunkZ] ?: continue
                if (recent == null || chunk.cacheTimestamp > recent.cacheTimestamp) {
                    recent = chunk
                }
            }
        }
        return recent
    }

    override fun getX(): Int = x
    override fun getZ(): Int = z

    companion object {
        private const val CHUNK_NOT_PRESENT: Byte = 0
        private const val CHUNK_PRESENT: Byte = 1

        const val CACHED_REGION_MAGIC: Int = 456022911
        private const val HEIGHT_REGION_MAGIC: Int = CACHED_REGION_MAGIC + 1

        private fun isLegacyHeight(height: Int): Boolean = height == 128 || height == 256 || height == 384

        internal fun matchesHeight(input: DataInputStream, expectedHeight: Int): Boolean = when (val magic = input.readInt()) {
            CACHED_REGION_MAGIC -> isLegacyHeight(expectedHeight)
            HEIGHT_REGION_MAGIC -> input.readInt() == expectedHeight
            else -> throw IOException("Bad magic value $magic")
        }

        private fun getRegionFile(cacheDir: Path, regionX: Int, regionZ: Int): Path =
            Paths.get(cacheDir.toString(), "r.$regionX.$regionZ.bcr")
    }
}
