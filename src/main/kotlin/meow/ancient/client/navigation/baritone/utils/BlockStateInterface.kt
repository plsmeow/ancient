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

package meow.ancient.client.navigation.baritone.utils

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import meow.ancient.client.navigation.baritone.cache.CachedRegion
import meow.ancient.client.navigation.baritone.cache.WorldData
import meow.ancient.client.navigation.baritone.utils.accessor.IClientChunkProvider
import meow.ancient.client.navigation.baritone.utils.pathing.BetterWorldBorder
import net.minecraft.client.multiplayer.ClientChunkCache
import net.minecraft.core.BlockPos
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.chunk.LevelChunkSection
import net.minecraft.world.level.chunk.status.ChunkStatus
import java.util.Arrays

open class BlockStateInterface {
    private val provider: ClientChunkCache?
    private val worldData: WorldData?
    @JvmField protected val world: Level?
    @JvmField val isPassableBlockPos: BlockPos.MutableBlockPos
    @JvmField val access: BlockGetter
    @JvmField val worldBorder: BetterWorldBorder
    private var prev: LevelChunk? = null
    private var prevCached: CachedRegion? = null
    private val useTheRealWorld: Boolean
    @JvmField val minY: Int
    @JvmField val maxY: Int
    private val height: Int
    private var cacheKeys: LongArray? = null
    private var cacheVals: Array<BlockState?>? = null
    private var cacheOwner: Thread? = null

    constructor(ctx: IPlayerContext) : this(ctx, false)

    constructor(ctx: IPlayerContext, copyLoadedChunks: Boolean) {
        world = ctx.world()
        worldBorder = BetterWorldBorder(world!!.getWorldBorder())
        worldData = ctx.worldData() as WorldData?
        provider = if (copyLoadedChunks) {
            (world.getChunkSource() as IClientChunkProvider).createThreadSafeCopy()
        } else {
            world.getChunkSource() as ClientChunkCache
        }
        useTheRealWorld = !Baritone.settings().pathThroughCachedOnly.value
        if (!ctx.minecraft().isSameThread()) {
            throw IllegalStateException("BlockStateInterface must be constructed on the main thread")
        }
        minY = world.dimensionType().minY()
        height = world.dimensionType().height()
        maxY = minY + height - 1
        isPassableBlockPos = BlockPos.MutableBlockPos()
        access = BlockStateInterfaceAccessWrapper(this)
    }

    @Synchronized
    open fun claimCache() {
        if (cacheOwner != null) return
        val keys = LongArray(1 shl CACHE_BITS)
        Arrays.fill(keys, -1L)
        cacheKeys = keys
        cacheVals = arrayOfNulls(1 shl CACHE_BITS)
        cacheOwner = Thread.currentThread()
    }

    @Synchronized
    open fun releaseCache() {
        if (cacheOwner !== Thread.currentThread()) return
        cacheOwner = null
        cacheKeys = null
        cacheVals = null
    }

    protected constructor(worldBorder: BetterWorldBorder, minY: Int, height: Int) {
        world = null
        this.worldBorder = worldBorder
        worldData = null
        provider = null
        useTheRealWorld = true
        this.minY = minY
        this.height = height
        maxY = minY + height - 1
        isPassableBlockPos = BlockPos.MutableBlockPos()
        access = BlockStateInterfaceAccessWrapper(this)
    }

    open fun worldContainsLoadedChunk(blockX: Int, blockZ: Int): Boolean = provider!!.hasChunk(blockX shr 4, blockZ shr 4)

    open fun get0(pos: BlockPos): BlockState = get0(pos.getX(), pos.getY(), pos.getZ())

    open fun get0(x: Int, y: Int, z: Int): BlockState {
        val shiftedY = y - minY
        if (shiftedY < 0 || shiftedY >= height) return AIR
        val keys = cacheKeys
        if (keys == null || cacheOwner !== Thread.currentThread()) return getUncached(x, shiftedY, z)
        val key = ((x and 0x3FFFFFF).toLong() shl 38) or ((z and 0x3FFFFFF).toLong() shl 12) or shiftedY.toLong()
        val slot = ((key * -7046029254386353131L) ushr (64 - CACHE_BITS)).toInt()
        if (keys[slot] == key) return cacheVals!![slot]!!
        val state = getUncached(x, shiftedY, z)
        keys[slot] = key
        cacheVals!![slot] = state
        return state
    }

    protected open fun getUncached(x: Int, y: Int, z: Int): BlockState {
        if (useTheRealWorld) {
            val cached = prev
            if (cached != null && cached.getPos().x() == x shr 4 && cached.getPos().z() == z shr 4) {
                return getFromChunk(cached, x, y + minY, z)
            }
            val chunk = provider!!.getChunk(x shr 4, z shr 4, ChunkStatus.FULL, false)
            if (chunk != null && !chunk.isEmpty()) {
                prev = chunk
                return getFromChunk(chunk, x, y + minY, z)
            }
        }
        var cached = prevCached
        if (cached == null || cached.getX() != x shr 9 || cached.getZ() != z shr 9) {
            if (worldData == null) return AIR
            val region = worldData.cache.getRegion(x shr 9, z shr 9) ?: return AIR
            prevCached = region
            cached = region
        }
        return cached.getBlock(x and 511, y + minY, z and 511) ?: AIR
    }

    open fun isLoaded(x: Int, z: Int): Boolean {
        var prevChunk = prev
        if (prevChunk != null && prevChunk.getPos().x() == x shr 4 && prevChunk.getPos().z() == z shr 4) return true
        prevChunk = provider!!.getChunk(x shr 4, z shr 4, ChunkStatus.FULL, false)
        if (prevChunk != null && !prevChunk.isEmpty()) {
            prev = prevChunk
            return true
        }
        var prevRegion = prevCached
        if (prevRegion != null && prevRegion.getX() == x shr 9 && prevRegion.getZ() == z shr 9) {
            return prevRegion.isCached(x and 511, z and 511)
        }
        if (worldData == null) return false
        prevRegion = worldData.cache.getRegion(x shr 9, z shr 9)
        if (prevRegion == null) return false
        prevCached = prevRegion
        return prevRegion.isCached(x and 511, z and 511)
    }

    companion object {
        private const val CACHE_BITS: Int = 16
        private val AIR: BlockState = Blocks.AIR.defaultBlockState()

        @JvmStatic
        fun getBlock(ctx: IPlayerContext, pos: BlockPos): Block = get(ctx, pos).getBlock()

        @JvmStatic
        fun get(ctx: IPlayerContext, pos: BlockPos): BlockState = BlockStateInterface(ctx).get0(pos.getX(), pos.getY(), pos.getZ())

        @JvmStatic
        fun getFromChunk(chunk: LevelChunk, x: Int, y: Int, z: Int): BlockState =
            getFromChunk(chunk.getSections(), x, y - chunk.getMinY(), z)

        @JvmStatic
        fun getFromChunk(sections: Array<LevelChunkSection>, x: Int, y: Int, z: Int): BlockState {
            val section = sections[y shr 4]
            if (section.hasOnlyAir()) return AIR
            return section.getBlockState(x and 15, y and 15, z and 15)
        }
    }
}
