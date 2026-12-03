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

import com.google.common.collect.ImmutableSet
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import meow.ancient.client.navigation.baritone.api.utils.BlockUtils
import meow.ancient.client.navigation.baritone.utils.pathing.PathingBlockType
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.dimension.DimensionType
import java.util.ArrayList
import java.util.Arrays
import java.util.BitSet

/**
 * @author Brady
 * @since 8/3/2018
 */
class CachedChunk internal constructor(
    x: Int,
    z: Int,
    height: Int,
    data: BitSet,
    overview: Array<BlockState>,
    specialBlockLocations: Map<String, List<BlockPos>>,
    cacheTimestamp: Long
) {
    @JvmField val height: Int = height

    /**
     * The size of the chunk data in bits. Equal to 16 KiB.
     *
     * Chunks are 16x16xH, each block requires 2 bits.
     */
    @JvmField val size: Int = size(height)

    /**
     * The size of the chunk data in bytes. Equal to 16 KiB for 256 height.
     */
    @JvmField val sizeInBytes: Int = sizeInBytes(size)

    /**
     * The chunk x coordinate
     */
    @JvmField val x: Int = x

    /**
     * The chunk z coordinate
     */
    @JvmField val z: Int = z

    /**
     * The actual raw data of this packed chunk.
     *
     * Each block is expressed as 2 bits giving a total of 16 KiB
     */
    private val data: BitSet = data
    private val special: Int2ObjectOpenHashMap<String>?
    /**
     * The block names of each surface level block for generating an overview
     */
    private val overview: Array<BlockState> = overview
    private val heightMap = IntArray(256)
    private val specialBlockLocations: Map<String, List<BlockPos>> = specialBlockLocations

    @JvmField val cacheTimestamp: Long = cacheTimestamp

    init {
        validateSize(data)
        if (specialBlockLocations.isEmpty()) {
            special = null
        } else {
            special = Int2ObjectOpenHashMap()
            setSpecial()
        }
        calculateHeightMap()
    }

    private fun setSpecial() {
        for ((key, positions) in specialBlockLocations) {
            for (pos in positions) {
                special!!.put(getPositionIndex(pos.getX(), pos.getY(), pos.getZ()), key)
            }
        }
    }

    fun getBlock(x: Int, y: Int, z: Int, dimension: DimensionType, dimensionId: ResourceKey<Level>): BlockState {
        if (y < 0 || y >= height) return Blocks.AIR.defaultBlockState()
        val index = getPositionIndex(x, y, z)
        val type = getType(index)
        val internalPos = z shl 4 or x
        if (heightMap[internalPos] == y && type != PathingBlockType.AVOID) {
            return overview[internalPos]
        }
        if (special != null) {
            val str = special.get(getPositionIndex(x, y + dimension.minY(), z))
            if (str != null) {
                return BlockUtils.stringToBlockRequired(str).defaultBlockState()
            }
        }

        if (type == PathingBlockType.SOLID) {
            if (y == dimension.logicalHeight() - 1 && dimension.hasCeiling()) {
                return Blocks.BEDROCK.defaultBlockState()
            }

            if ((dimensionId === Level.OVERWORLD || dimensionId === Level.NETHER) && y < 5) {
                return Blocks.OBSIDIAN.defaultBlockState()
            }
        }
        return ChunkPacker.pathingTypeToBlock(type, dimension, dimensionId)!!
    }

    private fun getType(index: Int): PathingBlockType = PathingBlockType.fromBits(data.get(index), data.get(index + 1))

    private fun calculateHeightMap() {
        calculateHeightMap(data, height, heightMap)
    }

    fun getOverview(): Array<BlockState> = overview

    fun getRelativeBlocks(): Map<String, List<BlockPos>> = specialBlockLocations

    fun getAbsoluteBlocks(blockType: String): ArrayList<BlockPos>? {
        if (specialBlockLocations[blockType] == null) {
            return null
        }
        val res = ArrayList<BlockPos>()
        for (pos in specialBlockLocations[blockType]!!) {
            res.add(BlockPos(pos.getX() + x * 16, pos.getY(), pos.getZ() + z * 16))
        }
        return res
    }

    fun toByteArray(): ByteArray = data.toByteArray()

    private fun validateSize(data: BitSet) {
        if (data.size() > size) {
            throw IllegalArgumentException("BitSet of invalid length provided")
        }
    }

    companion object {
        @JvmField
        val BLOCKS_TO_KEEP_TRACK_OF: ImmutableSet<Block> = ImmutableSet.Builder<Block>()
            .add(
                Blocks.ENDER_CHEST,
                Blocks.FURNACE,
                Blocks.CHEST,
                Blocks.TRAPPED_CHEST,
                Blocks.END_PORTAL,
                Blocks.END_PORTAL_FRAME,
                Blocks.SPAWNER,
                Blocks.BARRIER,
                Blocks.OBSERVER,
                Blocks.NETHER_PORTAL,
                Blocks.HOPPER,
                Blocks.BEACON,
                Blocks.BREWING_STAND,
                Blocks.CREEPER_HEAD,
                Blocks.CREEPER_WALL_HEAD,
                Blocks.DRAGON_HEAD,
                Blocks.DRAGON_WALL_HEAD,
                Blocks.PLAYER_HEAD,
                Blocks.PLAYER_WALL_HEAD,
                Blocks.ZOMBIE_HEAD,
                Blocks.ZOMBIE_WALL_HEAD,
                Blocks.SKELETON_SKULL,
                Blocks.SKELETON_WALL_SKULL,
                Blocks.WITHER_SKELETON_SKULL,
                Blocks.WITHER_SKELETON_WALL_SKULL,
                Blocks.ENCHANTING_TABLE,
                Blocks.ANVIL,
                Blocks.DRAGON_EGG,
                Blocks.JUKEBOX,
                Blocks.END_GATEWAY,
                Blocks.COBWEB,
                Blocks.NETHER_WART,
                Blocks.LADDER,
                Blocks.VINE
            )
            .addAll(Blocks.DYED_SHULKER_BOX.asList())
            .addAll(Blocks.BED.asList())
            .build()

        @JvmStatic fun size(dimensionHeight: Int): Int = 2 * 16 * 16 * dimensionHeight
        @JvmStatic fun sizeInBytes(size: Int): Int = size / 8
        @JvmStatic fun getPositionIndex(x: Int, y: Int, z: Int): Int = (x shl 1) or (z shl 5) or (y shl 9)

        @JvmStatic fun calculateHeightMap(data: BitSet, height: Int, heightMap: IntArray) {
            Arrays.fill(heightMap, 0)
            val words = data.toLongArray()
            val todo = LongArray(8)
            Arrays.fill(todo, 0x5555555555555555L)
            var left = 256
            var y = minOf(height - 1, words.size shr 3)
            while (y >= 0 && left > 0) {
                for (w in 0 until 8) {
                    val wi = (y shl 3) or w
                    if (todo[w] == 0L || wi >= words.size) {
                        continue
                    }
                    val v = words[wi]
                    val found = (v or (v ushr 1)) and todo[w]
                    todo[w] = todo[w] and found.inv()
                    var remaining = found
                    while (remaining != 0L) {
                        val bit = java.lang.Long.numberOfTrailingZeros(remaining)
                        val x = (bit and 31) shr 1
                        val z = (w shl 1) or (bit shr 5)
                        heightMap[z shl 4 or x] = y
                        left--
                        remaining = remaining and (remaining - 1)
                    }
                }
                y--
            }
        }
    }
}
