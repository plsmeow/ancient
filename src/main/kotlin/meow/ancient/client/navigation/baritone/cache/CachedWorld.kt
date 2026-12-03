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

import com.google.common.cache.CacheBuilder
import it.unimi.dsi.fastutil.longs.Long2ObjectMap
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import it.unimi.dsi.fastutil.longs.LongSets
import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.cache.ICachedWorld
import meow.ancient.client.navigation.baritone.api.cache.IWorldData
import meow.ancient.client.navigation.baritone.api.utils.Helper
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.Level
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.dimension.DimensionType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.ArrayList
import java.util.concurrent.LinkedBlockingQueue

/**
 * @author Brady
 * @since 8/4/2018
 */
class CachedWorld internal constructor(
    directory: Path,
    private val dimension: DimensionType,
    private val dimensionId: ResourceKey<Level>
) : ICachedWorld, Helper {
    private var cachedRegions: Long2ObjectMap<CachedRegion> = Long2ObjectOpenHashMap()
    private val diskLock = Any()
    private val pendingLoads: LongSet = LongSets.synchronize(LongOpenHashSet())
    private val directory: String
    private val toPackQueue = LinkedBlockingQueue<ChunkPos>()
    private val toPackMap: MutableMap<ChunkPos, LevelChunk> = CacheBuilder.newBuilder().softValues().build<ChunkPos, LevelChunk>().asMap()

    init {
        if (!Files.exists(directory)) {
            try {
                Files.createDirectories(directory)
            } catch (_: IOException) {
            }
        }
        this.directory = directory.toString()
        System.out.println("Cached world directory: $directory")
        Baritone.getExecutor().execute(PackerThread())
        Baritone.getExecutor().execute {
            try {
                Thread.sleep(30000)
                while (true) {
                    save()
                    Thread.sleep(600000)
                }
            } catch (e: InterruptedException) {
                e.printStackTrace()
            }
        }
    }

    override fun queueForPacking(chunk: LevelChunk) {
        if (toPackMap.put(chunk.getPos(), chunk) == null) {
            toPackQueue.add(chunk.getPos())
        }
    }

    override fun isCached(blockX: Int, blockZ: Int): Boolean {
        val region = getRegion(blockX shr 9, blockZ shr 9) ?: return false
        return region.isCached(blockX and 511, blockZ and 511)
    }

    fun regionLoaded(blockX: Int, blockZ: Int): Boolean = getRegion(blockX shr 9, blockZ shr 9) != null

    override fun getLocationsOf(block: String, maximum: Int, centerX: Int, centerZ: Int, maxRegionDistanceSq: Int): ArrayList<BlockPos> {
        val res = ArrayList<BlockPos>()
        val centerRegionX = centerX shr 9
        val centerRegionZ = centerZ shr 9

        var searchRadius = 0
        while (searchRadius <= maxRegionDistanceSq) {
            for (xoff in -searchRadius..searchRadius) {
                for (zoff in -searchRadius..searchRadius) {
                    val distance = xoff * xoff + zoff * zoff
                    if (distance != searchRadius) {
                        continue
                    }
                    val regionX = xoff + centerRegionX
                    val regionZ = zoff + centerRegionZ
                    val region = getOrCreateRegion(regionX, regionZ)
                    res.addAll(region.getLocationsOf(block))
                }
            }
            if (res.size >= maximum) {
                return res
            }
            searchRadius++
        }
        return res
    }

    private fun updateCachedChunk(chunk: CachedChunk) {
        val region = getOrCreateRegion(chunk.x shr 5, chunk.z shr 5)
        region.updateCachedChunk(chunk.x and 31, chunk.z and 31, chunk)
    }

    override fun save() {
        if (!Baritone.settings().chunkCaching.value) {
            System.out.println("Not saving to disk; chunk caching is disabled.")
            allRegions().forEach { region ->
                if (region != null) {
                    region.removeExpired()
                }
            }
            prune()
            return
        }
        val start = System.nanoTime() / 1000000L
        allRegions().parallelStream().forEach { region ->
            if (region != null) {
                region.save(directory)
            }
        }
        val now = System.nanoTime() / 1000000L
        System.out.println("World save took ${now - start}ms")
        prune()
    }

    @Synchronized
    private fun prune() {
        if (!Baritone.settings().pruneRegionsFromRAM.value) {
            return
        }
        val pruneCenter = guessPosition()
        for (region in allRegions()) {
            if (region == null) {
                continue
            }
            val distX = ((region.getX() shl 9) + 256) - pruneCenter.getX().toDouble()
            val distZ = ((region.getZ() shl 9) + 256) - pruneCenter.getZ().toDouble()
            val dist = Math.sqrt(distX * distX + distZ * distZ)
            if (dist > 1024) {
                logDebug("Deleting cached region from ram")
                cachedRegions.remove(getRegionID(region.getX(), region.getZ()))
            }
        }
    }

    private fun guessPosition(): BlockPos {
        for (ibaritone in BaritoneAPI.getProvider().getAllBaritones()) {
            val data = ibaritone.getWorldProvider().getCurrentWorld()
            if (data != null && data.getCachedWorld() === this && ibaritone.getPlayerContext().player() != null) {
                return ibaritone.getPlayerContext().playerFeet()
            }
        }
        var mostRecentlyModified: CachedChunk? = null
        for (region in allRegions()) {
            if (region == null) {
                continue
            }
            val chunk = region.mostRecentlyModified() ?: continue
            if (mostRecentlyModified == null || mostRecentlyModified!!.cacheTimestamp < chunk.cacheTimestamp) {
                mostRecentlyModified = chunk
            }
        }
        if (mostRecentlyModified == null) {
            return BlockPos(0, 0, 0)
        }
        return BlockPos((mostRecentlyModified!!.x shl 4) + 8, 0, (mostRecentlyModified!!.z shl 4) + 8)
    }

    @Synchronized
    private fun allRegions(): List<CachedRegion> = ArrayList(cachedRegions.values)

    override fun reloadAllFromDisk() {
        val start = System.nanoTime() / 1000000L
        allRegions().forEach { region ->
            region.load(directory)
        }
        val now = System.nanoTime() / 1000000L
        System.out.println("World load took ${now - start}ms")
    }


    @Synchronized
    override fun getRegion(regionX: Int, regionZ: Int): CachedRegion? = cachedRegions.get(getRegionID(regionX, regionZ))

    private fun getOrCreateRegion(regionX: Int, regionZ: Int): CachedRegion {
        var region = getRegion(regionX, regionZ)
        if (region != null) {
            return region
        }
        synchronized(diskLock) {
            region = getRegion(regionX, regionZ)
            if (region != null) {
                return region!!
            }
            val newRegion = CachedRegion(regionX, regionZ, dimension, dimensionId)
            newRegion.load(directory)
            synchronized(this) {
                cachedRegions.put(getRegionID(regionX, regionZ), newRegion)
            }
            return newRegion
        }
    }

    fun tryLoadFromDisk(regionX: Int, regionZ: Int) {
        getOrCreateRegion(regionX, regionZ)
    }

    fun tryLoadFromDiskAsync(regionX: Int, regionZ: Int) {
        val id = getRegionID(regionX, regionZ)
        if (!pendingLoads.add(id)) {
            return
        }
        Baritone.getExecutor().execute {
            try {
                getOrCreateRegion(regionX, regionZ)
            } finally {
                pendingLoads.remove(id)
            }
        }
    }

    private fun getRegionID(regionX: Int, regionZ: Int): Long {
        if (!isRegionInWorld(regionX, regionZ)) {
            return 0
        }
        return (regionX.toLong() and 0xFFFFFFFFL) or ((regionZ.toLong() and 0xFFFFFFFFL) shl 32)
    }

    private fun isRegionInWorld(regionX: Int, regionZ: Int): Boolean =
        regionX <= REGION_MAX && regionX >= -REGION_MAX && regionZ <= REGION_MAX && regionZ >= -REGION_MAX

    private inner class PackerThread : Runnable {
        override fun run() {
            while (true) {
                try {
                    val pos = toPackQueue.take()
                    val chunk = toPackMap.remove(pos)
                    if (chunk == null) {
                        continue
                    }
                    if (toPackQueue.size > Baritone.settings().chunkPackerQueueMaxSize.value) {
                        continue
                    }
                    val cached = ChunkPacker.pack(chunk)
                    updateCachedChunk(cached)
                } catch (e: InterruptedException) {
                    e.printStackTrace()
                    break
                } catch (th: Throwable) {
                    th.printStackTrace()
                }
            }
        }
    }

    companion object {
        private const val REGION_MAX = 30_000_000 / 512 + 1
    }
}
