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

package meow.ancient.client.navigation.baritone.api.cache

import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMetaLookup
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import net.minecraft.core.BlockPos
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.Block

interface IWorldScanner {
    fun scanChunkRadius(ctx: IPlayerContext, filter: BlockOptionalMetaLookup, max: Int, yLevelThreshold: Int, maxSearchRadius: Int): List<BlockPos>
    fun scanChunkRadius(ctx: IPlayerContext, filter: List<Block>, max: Int, yLevelThreshold: Int, maxSearchRadius: Int): List<BlockPos> =
        scanChunkRadius(ctx, BlockOptionalMetaLookup(*filter.toTypedArray()), max, yLevelThreshold, maxSearchRadius)
    fun scanChunk(ctx: IPlayerContext, filter: BlockOptionalMetaLookup, pos: ChunkPos, max: Int, yLevelThreshold: Int): List<BlockPos>
    fun scanChunk(ctx: IPlayerContext, blocks: List<Block>, pos: ChunkPos, max: Int, yLevelThreshold: Int): List<BlockPos> =
        scanChunk(ctx, BlockOptionalMetaLookup(blocks), pos, max, yLevelThreshold)
    fun repack(ctx: IPlayerContext): Int
    fun repack(ctx: IPlayerContext, range: Int): Int
}
