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

import meow.ancient.client.navigation.baritone.api.cache.IWorldScanner
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMetaLookup
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import net.minecraft.client.multiplayer.ClientChunkCache
import net.minecraft.core.BlockPos
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.chunk.LevelChunk
import java.util.ArrayList
import java.util.Collections
import java.util.Comparator
import java.util.stream.IntStream

@Suppress("NULL_FOR_NONNULL_TYPE")
enum class WorldScanner : IWorldScanner {
    INSTANCE;

    override fun scanChunkRadius(ctx: IPlayerContext, filter: BlockOptionalMetaLookup, max: Int, yLevelThreshold: Int, maxSearchRadius: Int): List<BlockPos> {
        val res = ArrayList<BlockPos>()
        if (filter.blocks().isEmpty()) {
            return res
        }
        val chunkProvider = ctx.world().chunkSource as ClientChunkCache
        val maxSearchRadiusSq = maxSearchRadius * maxSearchRadius
        val playerChunkX = ctx.playerFeet().x shr 4
        val playerChunkZ = ctx.playerFeet().z shr 4
        val playerY = ctx.playerFeet().y - ctx.world().dimensionType().minY()
        val playerYBlockStateContainerIndex = playerY shr 4
        val coordinateIterationOrder = IntStream.range(0, ctx.world().dimensionType().height() / 16).boxed()
            .sorted(Comparator.comparingInt<Int> { y -> Math.abs(y - playerYBlockStateContainerIndex) }).mapToInt { it }.toArray()
        var searchRadiusSq = 0
        var foundWithinY = false
        while (true) {
            var allUnloaded = true
            var foundChunks = false
            var xoff = -searchRadiusSq
            while (xoff <= searchRadiusSq) {
                var zoff = -searchRadiusSq
                while (zoff <= searchRadiusSq) {
                    val distance = xoff * xoff + zoff * zoff
                    if (distance != searchRadiusSq) {
                        zoff++
                        continue
                    }
                    foundChunks = true
                    val chunkX = xoff + playerChunkX
                    val chunkZ = zoff + playerChunkZ
                    val chunk = chunkProvider.getChunk(chunkX, chunkZ, null, false)
                    if (chunk == null) {
                        zoff++
                        continue
                    }
                    allUnloaded = false
                    if (scanChunkInto(chunkX shl 4, chunkZ shl 4, ctx.world().dimensionType().minY(), chunk, filter, res, max, yLevelThreshold, playerY, coordinateIterationOrder)) {
                        foundWithinY = true
                    }
                    zoff++
                }
                xoff++
            }
            if ((allUnloaded && foundChunks) || (res.size >= max && (searchRadiusSq > maxSearchRadiusSq || (searchRadiusSq > 1 && foundWithinY)))) {
                return res
            }
            searchRadiusSq++
        }
    }

    override fun scanChunk(ctx: IPlayerContext, filter: BlockOptionalMetaLookup, pos: ChunkPos, max: Int, yLevelThreshold: Int): List<BlockPos> {
        if (filter.blocks().isEmpty()) {
            return Collections.emptyList()
        }
        val chunkProvider = ctx.world().chunkSource as ClientChunkCache
        val chunk = chunkProvider.getChunk(pos.x(), pos.z(), null, false)
        val playerY = ctx.playerFeet().y
        if (chunk == null || chunk.isEmpty) {
            return Collections.emptyList()
        }
        val res = ArrayList<BlockPos>()
        scanChunkInto(pos.x() shl 4, pos.z() shl 4, ctx.world().dimensionType().minY(), chunk, filter, res, max, yLevelThreshold, playerY,
            IntStream.range(0, ctx.world().dimensionType().height() / 16).toArray())
        return res
    }

    override fun repack(ctx: IPlayerContext): Int = repack(ctx, 40)

    override fun repack(ctx: IPlayerContext, range: Int): Int {
        val chunkProvider = ctx.world().chunkSource
        val cachedWorld = ctx.worldData().getCachedWorld()
        val playerPos = ctx.playerFeet()
        val playerChunkX = playerPos.x shr 4
        val playerChunkZ = playerPos.z shr 4
        val minX = playerChunkX - range
        val minZ = playerChunkZ - range
        val maxX = playerChunkX + range
        val maxZ = playerChunkZ + range
        var queued = 0
        var x = minX
        while (x <= maxX) {
            var z = minZ
            while (z <= maxZ) {
                val chunk = chunkProvider.getChunk(x, z, false)
                if (chunk != null && !chunk.isEmpty) {
                    queued++
                    cachedWorld.queueForPacking(chunk)
                }
                z++
            }
            x++
        }
        return queued
    }

    private fun scanChunkInto(chunkX: Int, chunkZ: Int, minY: Int, chunk: LevelChunk, filter: BlockOptionalMetaLookup, result: MutableCollection<BlockPos>, max: Int, yLevelThreshold: Int, playerY: Int, coordinateIterationOrder: IntArray): Boolean {
        val chunkInternalStorageArray = chunk.sections
        var foundWithinY = false
        for (y0 in coordinateIterationOrder) {
            val section = chunkInternalStorageArray[y0]
            if (section == null || section.hasOnlyAir()) {
                continue
            }
            val yReal = y0 shl 4
            val bsc = section.states
            var yy = 0
            while (yy < 16) {
                var z = 0
                while (z < 16) {
                    var x = 0
                    while (x < 16) {
                        val state = bsc.get(x, yy, z)
                        if (filter.has(state)) {
                            val y = yReal or yy
                            if (result.size >= max) {
                                if (Math.abs(y - playerY) < yLevelThreshold) {
                                    foundWithinY = true
                                } else {
                                    if (foundWithinY) {
                                        return true
                                    }
                                }
                            }
                            result.add(BlockPos(chunkX or x, y + minY, chunkZ or z))
                        }
                        x++
                    }
                    z++
                }
                yy++
            }
        }
        return foundWithinY
    }
}
