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

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.event.events.BlockChangeEvent
import meow.ancient.client.navigation.baritone.process.elytra.pathfinder.Chunk
import meow.ancient.client.navigation.baritone.process.elytra.pathfinder.NetherPathfinder
import meow.ancient.client.navigation.baritone.process.elytra.pathfinder.PathFinder
import meow.ancient.client.navigation.baritone.process.elytra.pathfinder.Raytracer
import meow.ancient.client.navigation.baritone.utils.accessor.IPalettedContainer
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.phys.Vec3
import java.lang.ref.SoftReference
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.Lock
import java.util.concurrent.locks.ReentrantReadWriteLock

class NetherPathfinderContext internal constructor(seed: Long, cache: Path?, @JvmField val minY: Int, height: Int, private val dimension: ResourceKey<Level>) : IElytraPathFinder {
    constructor(seed: Long, cache: Path?, world: Level) : this(seed, cache, world.dimensionType().minY(), world.dimensionType().height(), world.dimension())

    @JvmField val rwl = ReentrantReadWriteLock()
    @JvmField val readLock: ReentrantReadWriteLock.ReadLock = rwl.readLock()
    @JvmField val writeLock: ReentrantReadWriteLock.WriteLock = rwl.writeLock()
    @JvmField val effectiveHeight = height.coerceAtLeast(1)
    @JvmField val context: NetherPathfinder
    private val seed = seed
    private val writeExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val readExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val stopped = java.util.concurrent.atomic.AtomicBoolean()
    private val pending = java.util.concurrent.ConcurrentHashMap.newKeySet<CompletableFuture<*>>()
    private val boi: BlockStateOctreeInterface
    init {
        val dim = if (dimension === Level.NETHER) NetherPathfinder.Dimension.NETHER else if (dimension === Level.END) NetherPathfinder.Dimension.END else NetherPathfinder.Dimension.OVERWORLD
        val searchHeight = if (dim === NetherPathfinder.Dimension.NETHER && !Baritone.settings().elytraAllowAboveRoof.value) {
            (NETHER_ROOF_Y - minY).coerceIn(1, effectiveHeight)
        } else effectiveHeight
        context = NetherPathfinder(seed, cache?.toString(), dim, effectiveHeight, searchHeight)
        boi = BlockStateOctreeInterface(this)
    }
    fun hasChunk(pos: ChunkPos): Boolean = context.hasChunkFromCaller(pos.x(), pos.z())
    fun queueCacheCulling(chunkX: Int, chunkZ: Int, maxDistanceBlocks: Int) {
        if (stopped.get()) return
        writeExecutor.execute {
            writeLock.lock()
            try {
                boi.chunk = null
                context.cullFarChunks(chunkX, chunkZ, maxDistanceBlocks)
            } finally { writeLock.unlock() }
        }
    }
    fun queueForPacking(chunkIn: LevelChunk) {
        if (stopped.get()) return
        val ref = SoftReference(chunkIn)
        writeExecutor.execute {
            val chunk = ref.get()
            if (chunk != null) {
                writeLock.lock()
                try {
                    boi.chunk = null
                    val packed = context.allocateAndInsertChunk(chunk.getPos().x(), chunk.getPos().z())
                    writeChunkData(chunk, packed)
                } finally { writeLock.unlock() }
            }
        }
    }
    fun queueBlockUpdate(event: BlockChangeEvent) {
        queueBlockUpdateAsync(event)
    }

    internal fun queueBlockUpdateAsync(event: BlockChangeEvent): CompletableFuture<Void> {
        if (stopped.get()) return CompletableFuture.failedFuture(java.util.concurrent.CancellationException())
        val future = CompletableFuture.runAsync({
            val chunkPos = event.getChunkPos()
            writeLock.lock()
            try {
                val chunk = context.getChunk(chunkPos.x(), chunkPos.z()) ?: return@runAsync
                event.getBlocks().forEach { pair ->
                    val pos = pair.first()
                    val relativeY = pos.getY() - minY
                    if (PathFinder.isInBounds(effectiveHeight, relativeY)) {
                        val isSolid = !pair.second().isAir()
                        chunk.setBlock(pos.getX() and 15, relativeY, pos.getZ() and 15, isSolid)
                    }
                }
            } finally { writeLock.unlock() }
        }, writeExecutor)
        pending.add(future)
        future.whenComplete { _, _ -> pending.remove(future) }
        if (stopped.get()) future.cancel(true)
        return future
    }
    override fun pathFindAsync(src: BlockPos, dst: BlockPos): CompletableFuture<UnpackedSegment> {
        if (stopped.get()) return CompletableFuture.failedFuture(java.util.concurrent.CancellationException())
        val srcY = src.getY() - minY
        val dstY = dst.getY() - minY
        val generate = Baritone.settings().elytraPredictTerrain.value && dimension === Level.NETHER
        val l: Lock = if (generate) writeLock else readLock
        val exec = if (generate) writeExecutor else readExecutor
        val future = CompletableFuture.supplyAsync({
            l.lockInterruptibly()
            try {
                val segment = context.pathFind(src.getX(), srcY, src.getZ(), dst.getX(), dstY, dst.getZ(), !Baritone.settings().elytraAllowTightSpaces.value, false, 10000, !generate, 8.0)
                    ?: throw PathCalculationException("Path calculation failed")
                UnpackedSegment(UnpackedSegment.from(segment).collect().stream().map { pos -> pos.above(minY) }, segment.finished)
            } finally { l.unlock() }
        }, exec)
        pending.add(future)
        future.whenComplete { _, _ -> pending.remove(future) }
        if (stopped.get()) future.cancel(true)
        return future
    }
    fun raytrace(startX: Double, startY: Double, startZ: Double, endX: Double, endY: Double, endZ: Double): Boolean =
        Raytracer.raytrace(context, startX, startY - minY, startZ, endX, endY - minY, endZ, NetherPathfinder.CacheMiss.SOLID) == null
    fun raytrace(start: Vec3, end: Vec3): Boolean = raytrace(start.x, start.y, start.z, end.x, end.y, end.z)
    fun raytrace(count: Int, src: DoubleArray, dst: DoubleArray, visibility: Int): Boolean {
        if (src.size != count * 3 || dst.size != count * 3) throw IllegalArgumentException("Bad array lengths")
        when (visibility) {
            Visibility.ALL -> { for (j in 0 until count) if (!clear(src, dst, j)) return false; return true }
            Visibility.NONE -> { for (j in 0 until count) if (clear(src, dst, j)) return false; return true }
            Visibility.ANY -> { for (j in 0 until count) if (clear(src, dst, j)) return true; return false }
            else -> throw IllegalArgumentException("lol")
        }
    }
    private fun clear(src: DoubleArray, dst: DoubleArray, i: Int): Boolean {
        val o = i * 3
        return raytrace(src[o], src[o + 1], src[o + 2], dst[o], dst[o + 1], dst[o + 2])
    }
    fun raytrace(count: Int, src: DoubleArray, dst: DoubleArray, hitsOut: BooleanArray, hitPosOut: DoubleArray?) {
        if (src.size != count * 3 || dst.size != count * 3) throw IllegalArgumentException("Bad array lengths")
        for (j in 0 until count) {
            val o = j * 3
            val hit = Raytracer.raytrace(context, src[o], src[o + 1] - minY, src[o + 2], dst[o], dst[o + 1] - minY, dst[o + 2], NetherPathfinder.CacheMiss.SOLID)
            hitsOut[j] = hit != null
            if (hit != null && hitPosOut != null) {
                hitPosOut[o] = hit.x
                hitPosOut[o + 1] = hit.y + minY
                hitPosOut[o + 2] = hit.z
            }
        }
    }
    fun passable(x: Int, y: Int, z: Int): Boolean = !boi.get0(x, y, z)
    fun cancel() { context.cancel() }
    internal fun stop() {
        cancel()
        stopped.set(true)
        pending.forEach { it.cancel(true) }
        readExecutor.shutdownNow()
        writeExecutor.shutdownNow()
    }
    fun destroy() {
        stop()
        try {
            while (!readExecutor.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS)) {}
            while (!writeExecutor.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS)) {}
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            context.close()
        }
    }
    fun getSeed(): Long = seed
    fun acquireReadLock() { readLock.lock() }
    fun tryAcquireReadLock(): Boolean = readLock.tryLock()
    fun releaseReadLock() { readLock.unlock() }
    fun getMaxHeight(): Int = effectiveHeight
    class Visibility private constructor() {
        companion object {
            const val ALL = 0
            const val NONE = 1
            const val ANY = 2
        }
    }
    companion object {
        internal const val NETHER_ROOF_Y = 128

        @JvmStatic private fun writeChunkData(chunk: LevelChunk, packed: Chunk) {
            try {
                val chunkInternalStorageArray = chunk.getSections()
                val maxSections = minOf(chunkInternalStorageArray.size, packed.sectionCount)
                for (y0 in 0 until maxSections) {
                    val extendedblockstorage = chunkInternalStorageArray[y0]
                    if (extendedblockstorage == null || extendedblockstorage.hasOnlyAir()) continue
                    val bsc = extendedblockstorage.getStates()
                    val iPalettedContainer = bsc as IPalettedContainer<BlockState>
                    val palette = iPalettedContainer.getPalette()
                    var airId = -1; var caveAirId = -1; var redMushroomId = -1; var brownMushroomId = -1
                    for (i in 0 until palette.getSize()) {
                        val bs = palette.valueFor(i)
                        if (bs === Blocks.AIR.defaultBlockState()) airId = i
                        else if (bs === Blocks.CAVE_AIR.defaultBlockState()) caveAirId = i
                        else if (bs === Blocks.RED_MUSHROOM.defaultBlockState()) redMushroomId = i
                        else if (bs === Blocks.BROWN_MUSHROOM.defaultBlockState()) brownMushroomId = i
                    }
                    if ((airId == -1) and (caveAirId == -1)) { packed.fillSection(y0, true); continue }
                    val array = iPalettedContainer.getStorage() ?: continue
                    val longArray = array.getRaw()
                    val arraySize = array.getSize()
                    val bitsPerEntry = array.getBits()
                    val maxEntryValue = (1L shl bitsPerEntry) - 1L
                    val yReal = y0 shl 4
                    var i = 0
                    var idx = 0
                    while (i < longArray.size && idx < arraySize) {
                        val l = longArray[i]
                        var offset = 0
                        while (offset <= (64 - bitsPerEntry) && idx < arraySize) {
                            val value = ((l shr offset) and maxEntryValue).toInt()
                            val x = idx and 15
                            val y = yReal + (idx shr 8)
                            val z = (idx shr 4) and 15
                            if ((!((value == airId) or (value == caveAirId))) and (value != redMushroomId) and (value != brownMushroomId)) packed.setBlock(x, y, z, true)
                            offset += bitsPerEntry
                            ++idx
                        }
                        ++i
                    }
                }
            } catch (e: Exception) { e.printStackTrace(); throw RuntimeException(e) }
        }
    }
}
