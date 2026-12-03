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
import meow.ancient.client.navigation.baritone.utils.accessor.IPalettedContainer
import net.minecraft.core.BlockPos
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.GlobalPalette
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.chunk.LevelChunkSection
import net.minecraft.world.level.chunk.Palette
import net.minecraft.world.level.chunk.PalettedContainer
import net.minecraft.world.level.chunk.SingleValuePalette
import java.util.ArrayList
import java.util.stream.Collectors
import java.util.stream.Stream

enum class FasterWorldScanner : IWorldScanner {
    INSTANCE;

    override fun scanChunkRadius(ctx: IPlayerContext, filter: BlockOptionalMetaLookup, max: Int, yLevelThreshold: Int, maxSearchRadius: Int): List<BlockPos> {
        if (FasterWorldScanner::class.java.desiredAssertionStatus() && ctx.world() == null) {
            throw AssertionError()
        }
        if (maxSearchRadius < 0) {
            throw IllegalArgumentException("chunkRange must be >= 0")
        }
        return scanChunksInternal(ctx, filter, getChunkRange(ctx.playerFeet().x shr 4, ctx.playerFeet().z shr 4, maxSearchRadius), max)
    }

    override fun scanChunk(ctx: IPlayerContext, filter: BlockOptionalMetaLookup, pos: ChunkPos, max: Int, yLevelThreshold: Int): List<BlockPos> {
        var stream = scanChunkInternal(ctx, filter, pos, max)
        if (max >= 0) {
            stream = stream.limit(max.toLong())
        }
        return stream.collect(Collectors.toList())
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

    private fun scanChunksInternal(ctx: IPlayerContext, lookup: BlockOptionalMetaLookup, chunkPositions: List<ChunkPos>, maxBlocks: Int): List<BlockPos> {
        if (FasterWorldScanner::class.java.desiredAssertionStatus() && ctx.world() == null) {
            throw AssertionError()
        }
        try {
            var posStream = chunkPositions.parallelStream().flatMap { p -> scanChunkInternal(ctx, lookup, p, maxBlocks) }
            if (maxBlocks >= 0) {
                posStream = posStream.limit(maxBlocks.toLong())
            }
            return posStream.collect(Collectors.toList())
        } catch (e: Exception) {
            e.printStackTrace()
            throw e
        }
    }

    private fun scanChunkInternal(ctx: IPlayerContext, lookup: BlockOptionalMetaLookup, pos: ChunkPos, max: Int): Stream<BlockPos> {
        val chunkProvider = ctx.world().chunkSource
        if (!chunkProvider.hasChunk(pos.x(), pos.z())) {
            return Stream.empty()
        }
        val chunkX = pos.x().toLong() shl 4
        val chunkZ = pos.z().toLong() shl 4
        val playerSectionY = (ctx.playerFeet().y - ctx.world().minY) shr 4
        val chunk = chunkProvider.getChunk(pos.x(), pos.z(), false)
        if (chunk == null) {
            return Stream.empty()
        }
        return collectChunkSections(lookup, chunk, chunkX, chunkZ, playerSectionY, if (max < 0) Int.MAX_VALUE else max).stream()
    }

    private fun collectChunkSections(lookup: BlockOptionalMetaLookup, chunk: LevelChunk, chunkX: Long, chunkZ: Long, playerSection: Int, max: Int): List<BlockPos> {
        val blocks = ArrayList<BlockPos>()
        val chunkY = chunk.minY
        val sections = chunk.sections
        val l = sections.size
        var i = playerSection - 1
        var j = playerSection
        while ((i >= 0 || j < l) && blocks.size < max) {
            if (j < l) {
                visitSection(lookup, sections[j], blocks, chunkX, chunkY + j * 16, chunkZ, max)
            }
            if (i >= 0 && blocks.size < max) {
                visitSection(lookup, sections[i], blocks, chunkX, chunkY + i * 16, chunkZ, max)
            }
            ++j
            --i
        }
        return blocks
    }

    @Suppress("UNCHECKED_CAST")
    private fun visitSection(lookup: BlockOptionalMetaLookup, section: LevelChunkSection?, blocks: MutableList<BlockPos>, chunkX: Long, sectionY: Int, chunkZ: Long, max: Int) {
        if (section == null || section.hasOnlyAir()) {
            return
        }
        val sectionContainer: PalettedContainer<BlockState> = section.states
        if ((sectionContainer as IPalettedContainer<BlockState>).getStorage() == null) {
            return
        }
        val palette = (sectionContainer as IPalettedContainer<BlockState>).getPalette()
        if (palette is SingleValuePalette<*>) {
            if (lookup.has(palette.valueFor(0))) {
                var x = 0
                while (x < 16) {
                    var y = 0
                    while (y < 16) {
                        var z = 0
                        while (z < 16 && blocks.size < max) {
                            blocks.add(BlockPos(chunkX.toInt() + x, sectionY + y, chunkZ.toInt() + z))
                            ++z
                        }
                        ++y
                    }
                    ++x
                }
            }
            return
        }
        val isInFilter = getIncludedFilterIndices(lookup, palette)
        if (isInFilter.isEmpty()) {
            return
        }
        val array = (section.states as IPalettedContainer<BlockState>).getStorage()!!
        val longArray = array.raw
        val arraySize = array.size
        val bitsPerEntry = array.bits
        val maxEntryValue = (1L shl bitsPerEntry) - 1L
        var i = 0
        var idx = 0
        while (i < longArray.size && idx < arraySize) {
            val l = longArray[i]
            var offset = 0
            while (offset <= 64 - bitsPerEntry && idx < arraySize) {
                val value = ((l shr offset) and maxEntryValue).toInt()
                if (value < isInFilter.size && isInFilter[value]) {
                    if (blocks.size >= max) {
                        return
                    }
                    blocks.add(BlockPos(chunkX.toInt() + ((idx and 255) and 15), sectionY + (idx shr 8), chunkZ.toInt() + ((idx and 255) shr 4)))
                }
                offset += bitsPerEntry
                ++idx
            }
            ++i
        }
    }

    private fun getIncludedFilterIndices(lookup: BlockOptionalMetaLookup, palette: Palette<BlockState>): BooleanArray {
        var commonBlockFound = false
        val paletteMap = getPalette(palette)
        if (paletteMap === PALETTE_REGISTRY_SENTINEL) {
            return getIncludedFilterIndicesFromRegistry(lookup)
        }
        val size = paletteMap.size
        val isInFilter = BooleanArray(size)
        var i = 0
        while (i < size) {
            val state = paletteMap[i]
            if (state != null && lookup.has(state)) {
                isInFilter[i] = true
                commonBlockFound = true
            } else {
                isInFilter[i] = false
            }
            i++
        }
        if (!commonBlockFound) {
            return BooleanArray(0)
        }
        return isInFilter
    }

    private fun getIncludedFilterIndicesFromRegistry(lookup: BlockOptionalMetaLookup): BooleanArray {
        val isInFilter = BooleanArray(Block.BLOCK_STATE_REGISTRY.size())
        for (bom in lookup.blocks()) {
            for (state in bom.getAllBlockStates()) {
                isInFilter[Block.BLOCK_STATE_REGISTRY.getId(state)] = true
            }
        }
        return isInFilter
    }

    companion object {
        private val PALETTE_REGISTRY_SENTINEL: Array<BlockState?> = arrayOfNulls(0)

        @JvmStatic
        fun getChunkRange(centerX: Int, centerZ: Int, chunkRadius: Int): List<ChunkPos> {
            val chunks = ArrayList<ChunkPos>()
            chunks.add(ChunkPos(centerX, centerZ))
            var i = 1
            while (i < chunkRadius) {
                var j = 0
                while (j <= i) {
                    chunks.add(ChunkPos(centerX - j, centerZ - i))
                    if (j != 0) {
                        chunks.add(ChunkPos(centerX + j, centerZ - i))
                        chunks.add(ChunkPos(centerX - j, centerZ + i))
                    }
                    chunks.add(ChunkPos(centerX + j, centerZ + i))
                    if (j != i) {
                        chunks.add(ChunkPos(centerX - i, centerZ - j))
                        chunks.add(ChunkPos(centerX + i, centerZ - j))
                        if (j != 0) {
                            chunks.add(ChunkPos(centerX - i, centerZ + j))
                            chunks.add(ChunkPos(centerX + i, centerZ + j))
                        }
                    }
                    j++
                }
                i++
            }
            return chunks
        }

        @JvmStatic
        private fun getPalette(palette: Palette<BlockState>): Array<BlockState?> {
            if (palette is GlobalPalette<*>) {
                return PALETTE_REGISTRY_SENTINEL
            } else {
                val size = palette.size
                val states = arrayOfNulls<BlockState>(size)
                var i = 0
                while (i < size) {
                    states[i] = palette.valueFor(i)
                    i++
                }
                return states
            }
        }
    }
}
