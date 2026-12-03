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

import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.utils.pathing.PathingBlockType
import meow.ancient.client.navigation.baritone.api.utils.BlockUtils
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.AirBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.DoublePlantBlock
import net.minecraft.world.level.block.FlowerBlock
import net.minecraft.world.level.block.TallGrassBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.chunk.LevelChunkSection
import net.minecraft.world.level.chunk.PalettedContainer
import net.minecraft.world.level.dimension.DimensionType
import net.minecraft.world.phys.Vec3
import java.util.ArrayList
import java.util.BitSet
import java.util.HashMap

/**
 * @author Brady
 * @since 8/3/2018
 */
class ChunkPacker private constructor() {
    companion object {
        @JvmStatic
        fun pack(chunk: LevelChunk): CachedChunk {
            val specialBlocks: MutableMap<String, MutableList<BlockPos>> = HashMap()
            val height = chunk.getLevel().dimensionType().height()
            val bitSet = BitSet(CachedChunk.size(height))
            val minY = chunk.getMinY()
            try {
                val chunkInternalStorageArray = chunk.getSections()
                for (y0 in 0 until height / 16) {
                    val extendedblockstorage: LevelChunkSection? = chunkInternalStorageArray[y0]
                    if (extendedblockstorage == null || extendedblockstorage.hasOnlyAir()) {
                        continue
                    }
                    val bsc: PalettedContainer<BlockState> = extendedblockstorage.getStates()
                    val yReal = y0 shl 4
                    for (y1 in 0 until 16) {
                        val y = y1 or yReal
                        for (z in 0 until 16) {
                            for (x in 0 until 16) {
                                val index = CachedChunk.getPositionIndex(x, y, z)
                                val state = bsc.get(x, y1, z)
                                val bits = getPathingBlockType(state, chunk, x, y + minY, z).getBits()
                                bitSet.set(index, bits[0])
                                bitSet.set(index + 1, bits[1])
                                val block = state.getBlock()
                                if (CachedChunk.BLOCKS_TO_KEEP_TRACK_OF.contains(block)) {
                                    val name = BlockUtils.blockToString(block)
                                    specialBlocks.computeIfAbsent(name) { ArrayList() }.add(BlockPos(x, y + minY, z))
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            val blocks = arrayOfNulls<BlockState>(256)
            for (z in 0 until 16) {
                for (x in 0 until 16) {
                    var y = height - 1
                    while (y >= 0) {
                        val index = CachedChunk.getPositionIndex(x, y, z)
                        if (bitSet.get(index) || bitSet.get(index + 1)) {
                            blocks[z shl 4 or x] = BlockStateInterface.getFromChunk(chunk, x, y + minY, z)
                            break
                        }
                        y--
                    }
                    if (y < 0) {
                        blocks[z shl 4 or x] = Blocks.AIR.defaultBlockState()
                    }
                }
            }
            @Suppress("UNCHECKED_CAST")
            return CachedChunk(
                chunk.getPos().x(),
                chunk.getPos().z(),
                height,
                bitSet,
                blocks as Array<BlockState>,
                specialBlocks,
                System.currentTimeMillis()
            )
        }

        private fun getPathingBlockType(state: BlockState, chunk: LevelChunk, x: Int, y: Int, z: Int): PathingBlockType {
            val block = state.getBlock()
            if (MovementHelper.isWater(state)) {
                if (MovementHelper.possiblyFlowing(state)) {
                    return PathingBlockType.AVOID
                }
                if (
                    (x != 15 && MovementHelper.possiblyFlowing(BlockStateInterface.getFromChunk(chunk, x + 1, y, z))) ||
                    (x != 0 && MovementHelper.possiblyFlowing(BlockStateInterface.getFromChunk(chunk, x - 1, y, z))) ||
                    (z != 15 && MovementHelper.possiblyFlowing(BlockStateInterface.getFromChunk(chunk, x, y, z + 1))) ||
                    (z != 0 && MovementHelper.possiblyFlowing(BlockStateInterface.getFromChunk(chunk, x, y, z - 1)))
                ) {
                    return PathingBlockType.AVOID
                }
                if (x == 0 || x == 15 || z == 0 || z == 15) {
                    val flow: Vec3 = state.getFluidState().getFlow(
                        chunk.getLevel(),
                        BlockPos(x + (chunk.getPos().x() shl 4), y, z + (chunk.getPos().z() shl 4))
                    )
                    if (flow.x != 0.0 || flow.z != 0.0) {
                        return PathingBlockType.WATER
                    }
                    return PathingBlockType.AVOID
                }
                return PathingBlockType.WATER
            }

            if (MovementHelper.avoidWalkingInto(state) || MovementHelper.isBottomSlab(state)) {
                return PathingBlockType.AVOID
            }
            if (block is AirBlock || block is TallGrassBlock || block is DoublePlantBlock || block is FlowerBlock) {
                return PathingBlockType.AIR
            }
            return PathingBlockType.SOLID
        }

        @JvmStatic
        fun pathingTypeToBlock(type: PathingBlockType, dimension: DimensionType, dimensionId: ResourceKey<Level>): BlockState? = when (type) {
            PathingBlockType.AIR -> Blocks.AIR.defaultBlockState()
            PathingBlockType.WATER -> Blocks.WATER.defaultBlockState()
            PathingBlockType.AVOID -> Blocks.LAVA.defaultBlockState()
            PathingBlockType.SOLID -> when {
                dimensionId === Level.NETHER -> Blocks.NETHERRACK.defaultBlockState()
                dimensionId === Level.END -> Blocks.END_STONE.defaultBlockState()
                else -> Blocks.STONE.defaultBlockState()
            }
        }
    }
}
