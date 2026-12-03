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

import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class NetherPathfinder(
    seed: Long,
    baritoneCacheDirCanBeNull: String?,
    dimension: Dimension,
    @JvmField val effectiveHeight: Int,
    internal val searchHeight: Int = effectiveHeight,
) : AutoCloseable {
    enum class CacheMiss { GENERATE, AIR, SOLID }
    enum class Dimension { OVERWORLD, NETHER, END }
    class Entry(@JvmField val fromCaller: Boolean, @JvmField val chunk: Chunk, @JvmField val x: Int, @JvmField val z: Int)
    private val chunks = ConcurrentHashMap<Long, Entry>()
    private val checkedRegions: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    private val cancelFlag = AtomicBoolean()
    private val generator = if (dimension === Dimension.NETHER) ChunkGeneratorHell.fromSeed(seed) else null
    private val air = Entry(false, Chunk.air(effectiveHeight), 0, 0)
    private val solid = Chunk.solid(effectiveHeight)
    private val baritoneCache = baritoneCacheDirCanBeNull
    private val seed = seed
    private val dimension = dimension
    init {
        require(searchHeight in 1..effectiveHeight) { "Invalid pathfinder search height" }
    }
    fun getSeed(): Long = seed
    fun getDimension(): Dimension = dimension
    fun getMaxHeight(): Int = effectiveHeight
    internal fun canGenerate(): Boolean = generator != null
    override fun close() {
        cancel()
        chunks.clear()
        checkedRegions.clear()
    }
    fun allocateAndInsertChunk(x: Int, z: Int): Chunk {
        val chunk = Chunk(effectiveHeight)
        chunks.put(key(x, z), Entry(true, chunk, x, z))
        return chunk
    }
    fun getChunkOrDefault(x: Int, z: Int, solid: Boolean): Chunk {
        val e = chunks.get(key(x, z))
        return e?.chunk ?: if (solid) this.solid else air.chunk
    }
    fun getChunk(x: Int, z: Int): Chunk? = chunks.get(key(x, z))?.chunk
    fun hasChunkFromCaller(x: Int, z: Int): Boolean {
        val e = chunks.get(key(x, z))
        return e != null && e.fromCaller
    }
    fun hasChunk(x: Int, z: Int): Boolean = chunks.containsKey(key(x, z))
    fun cullFarChunks(chunkX: Int, chunkZ: Int, maxDistanceBlocks: Int) {
        val distChunks = (maxDistanceBlocks / 16).toLong()
        val distSq = distChunks * distChunks
        val culledRegions = LongOpenHashSet()
        chunks.values.removeIf { entry ->
            val dx = (entry.x - chunkX).toLong()
            val dz = (entry.z - chunkZ).toLong()
            if (dx * dx + dz * dz > distSq) {
                culledRegions.add(key(entry.x shr 5, entry.z shr 5))
                true
            } else false
        }
        val iterator = culledRegions.iterator()
        while (iterator.hasNext()) checkedRegions.remove(iterator.nextLong())
    }
    fun chunkCount(): Int = chunks.size
    fun pathFind(x1: Int, y1: Int, z1: Int, x2: Int, y2: Int, z2: Int, atLeastX4: Boolean, refine: Boolean, failTimeoutInMillis: Int, defaultAirElseGenerate: Boolean, fakeChunkCost: Double): PathSegment? {
        if (!PathFinder.isInBounds(searchHeight, y1) || !PathFinder.isInBounds(searchHeight, y2)) throw IllegalArgumentException("Invalid y1 or y2")
        try {
            if (Thread.currentThread().isInterrupted) throw java.util.concurrent.CancellationException()
            val size = if (atLeastX4) Size.X4 else Size.X2
            val start = PathFinder.findAir(this, size, x1, y1, z1, defaultAirElseGenerate)
            val goal = PathFinder.findAir(this, size, x2, y2, z2, defaultAirElseGenerate)
            val path = PathFinder.findPathSegment(this, start, goal, atLeastX4, failTimeoutInMillis, defaultAirElseGenerate, fakeChunkCost) ?: return null
            return PathSegment(path.type === PathFinder.Path.Type.FINISHED, if (refine) Raytracer.refine(this, path.blocks) else path.blocks)
        } finally {
            cancelFlag.set(false)
        }
    }
    fun cancel(): Boolean = cancelFlag.getAndSet(true)
    fun isCancelled(): Boolean = cancelFlag.get()
    fun clearCancelled(): Boolean = cancelFlag.getAndSet(false)
    fun getChunkOrAir(cx: Int, cz: Int): Entry = chunks.get(key(cx, cz)) ?: air
    fun getRealChunkOrDefault(cx: Int, cz: Int, solid: Boolean): Chunk {
        val e = chunks.get(key(cx, cz))
        if (e == null || !e.fromCaller) return if (solid) this.solid else air.chunk
        return e.chunk
    }
    fun getOrGenChunk(cx: Int, cz: Int): Chunk {
        val key = key(cx, cz)
        val e = chunks.get(key)
        if (e != null) return e.chunk
        val generator = generator ?: return air.chunk
        val chunk = Chunk(effectiveHeight)
        generator.generateChunk(cx, cz, chunk)
        val previous = chunks.putIfAbsent(key, Entry(false, chunk, cx, cz))
        return previous?.chunk ?: chunk
    }
    fun getRealChunkFromCacheOrFakeChunkMaybeGen(cx: Int, cz: Int, fakeChunkMode: CacheMiss): Chunk {
        if (fakeChunkMode === CacheMiss.GENERATE) return getOrGenChunk(cx, cz)
        return getRealChunkOrDefault(cx, cz, fakeChunkMode === CacheMiss.SOLID)
    }
    fun tryLoadRegion(cx: Int, cz: Int): Long {
        val cache = baritoneCache ?: return 0
        val regionX = cx shr 5
        val regionZ = cz shr 5
        if (!checkedRegions.add(key(regionX, regionZ))) return 0
        val t1 = System.currentTimeMillis()
        val read = BaritoneRegion.load(cache, regionX, regionZ, effectiveHeight) { x, z, chunk -> chunks.putIfAbsent(key(x, z), Entry(true, chunk, x, z)) }
        return if (read) System.currentTimeMillis() - t1 else 0
    }
    companion object {
        @JvmStatic fun key(x: Int, z: Int): Long = ((x.toLong() shl 32) or (z.toLong() and 0xFFFFFFFFL)) * -7046029254386353131L
    }
}
