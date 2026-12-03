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
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import meow.ancient.client.navigation.baritone.api.utils.Pair
import net.minecraft.core.BlockPos
import net.minecraft.core.Vec3i
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.levelgen.Heightmap
import java.util.LinkedList
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException

open class BuildLimitPathFinder(ctx: IPlayerContext?, netherCtx: NetherPathfinderContext?) : IElytraPathFinder {
    @JvmField val flightLevel: Int
    @JvmField val playerCtx: IPlayerContext
    @JvmField val netherCtx: NetherPathfinderContext
    private val highestBlock: Int
    init {
        if (ctx == null) throw IllegalArgumentException("IPlayerContext cannot be null")
        playerCtx = ctx
        if (netherCtx == null) throw IllegalArgumentException("NetherPathfinderContext cannot be null")
        highestBlock = netherCtx.minY + netherCtx.getMaxHeight() - 1
        flightLevel = highestBlock + 16
        this.netherCtx = netherCtx
    }
    open fun generateDirectPath(start: BetterBlockPos, destination: BetterBlockPos, bufferDistance: Int, maxPathSize: Int): Pair<MutableList<BetterBlockPos>, Boolean> {
        val path = LinkedList<BetterBlockPos>()
        val stepDistance = 32
        val startFixed = if (start.y == flightLevel) start else BetterBlockPos(start.getX(), flightLevel, start.getZ())
        val destinationFixed = if (destination.y == flightLevel) destination else BetterBlockPos(destination.getX(), flightLevel, destination.getZ())
        var cur = startFixed
        path.add(cur)
        while (path.size < maxPathSize) {
            val deltaX = (destinationFixed.getX() - cur.getX()).toDouble()
            val deltaZ = (destinationFixed.getZ() - cur.getZ()).toDouble()
            val remainingDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ)
            val remainingDistanceSq = deltaX * deltaX + deltaZ * deltaZ
            if (remainingDistanceSq <= bufferDistance * bufferDistance) return Pair(path, true)
            else if (remainingDistance <= stepDistance) { path.add(destinationFixed); return Pair(path, true) }
            val stepRatio = stepDistance / remainingDistance
            val nextX = Math.round(cur.getX() + deltaX * stepRatio).toInt()
            val nextZ = Math.round(cur.getZ() + deltaZ * stepRatio).toInt()
            cur = BetterBlockPos(nextX, flightLevel, nextZ)
            path.add(cur)
        }
        return Pair(path, false)
    }
    open fun generateTransitionUp(start: BetterBlockPos, destination: BetterBlockPos): Pair<MutableList<BetterBlockPos>, Boolean> {
        val deltaX = (destination.getX() - start.getX()).toDouble()
        val deltaZ = (destination.getZ() - start.getZ()).toDouble()
        val distance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ)
        val scale = 8 / distance
        val stepX = deltaX * scale; val stepZ = deltaZ * scale
        val startChunk = ChunkPos(start.x shr 4, start.z shr 4)
        if (!isSkyClear(startChunk, start.y)) return Pair(LinkedList(), false)
        val path = LinkedList<BetterBlockPos>()
        val middlePos = startChunk.getMiddleBlockPosition(highestBlock + 4)
        for (i in 2..2) {
            val next = BetterBlockPos((middlePos.getX() + stepX * i).toInt(), highestBlock + i * 8, (middlePos.getZ() + stepZ * i).toInt())
            path.add(next)
        }
        return Pair(path, true)
    }
    open fun generateTransitionDown(start: BetterBlockPos): Pair<MutableList<BetterBlockPos>, Boolean> {
        val startChunk = ChunkPos(start.x shr 4, start.z shr 4)
        val path = LinkedList<BetterBlockPos>()
        if (!isSkyClear(startChunk, maxOf(netherCtx.minY, highestBlock - 16))) return Pair(LinkedList(), false)
        path.add(BetterBlockPos(startChunk.getMiddleBlockPosition(maxOf(netherCtx.minY, highestBlock - 8))))
        return Pair(path, true)
    }
    open fun isSkyClear(pos: ChunkPos, y: Int): Boolean {
        if (!playerCtx.world().getChunkSource().hasChunk(pos.x(), pos.z())) return false
        for (x in 0 until 16) for (z in 0 until 16) {
            val blockPos = pos.getBlockAt(x, y, z)
            val height = playerCtx.world().getHeight(Heightmap.Types.MOTION_BLOCKING, blockPos.getX(), blockPos.getZ())
            if (height > y) return false
        }
        return true
    }
    override fun pathFindAsync(src: BlockPos, dst: BlockPos): CompletableFuture<UnpackedSegment> {
        val maxDirectPathSize = 500
        val maxDistance = if (Baritone.settings().elytraLongDistanceThreshold.value >= 32) Baritone.settings().elytraLongDistanceThreshold.value.toDouble() else Double.POSITIVE_INFINITY
        val distanceXZ = src.distSqr(Vec3i(dst.getX(), src.getY(), dst.getZ()))
        val isLongDistance = distanceXZ > maxDistance * maxDistance
        val srcAboveSupportedHeight = src.getY() >= highestBlock
        val dstAboveSupportedHeight = dst.getY() >= highestBlock
        if (srcAboveSupportedHeight && dstAboveSupportedHeight) {
            val path = generateDirectPath(BetterBlockPos(src), BetterBlockPos(dst), 0, maxDirectPathSize)
            return CompletableFuture.completedFuture(UnpackedSegment(path.first().stream(), path.second()))
        }
        if (isLongDistance) {
            if (srcAboveSupportedHeight) {
                val directPath = generateDirectPath(BetterBlockPos(src), BetterBlockPos(dst), maxDistance.toInt(), maxDirectPathSize)
                return CompletableFuture.completedFuture(UnpackedSegment(directPath.first().stream(), if (dstAboveSupportedHeight) directPath.second() else false))
            } else {
                val transition = generateTransitionUp(BetterBlockPos(src), BetterBlockPos(dst))
                val path = transition.first()
                val success = transition.second()
                if (success) {
                    val directPath = generateDirectPath(path[path.size - 1], BetterBlockPos(dst), maxDistance.toInt(), maxDirectPathSize)
                    path.addAll(directPath.first())
                    return CompletableFuture.completedFuture(UnpackedSegment(path.stream(), if (dstAboveSupportedHeight) directPath.second() else false))
                }
            }
            val deltaX = (dst.getX() - src.getX()).toDouble()
            val deltaZ = (dst.getZ() - src.getZ()).toDouble()
            val scale = (maxDistance / 2) / Math.sqrt(deltaX * deltaX + deltaZ * deltaZ)
            val stepX = deltaX * scale; val stepZ = deltaZ * scale
            val midDst = BlockPos((src.getX() + stepX).toInt(), highestBlock, (src.getZ() + stepZ).toInt())
            return incompletePathfind(src, midDst)
        } else {
            if (srcAboveSupportedHeight) {
                val transition = generateTransitionDown(BetterBlockPos(src))
                val path = transition.first()
                val success = transition.second()
                if (!success) {
                    val newDest = if (distanceXZ > 32) BetterBlockPos(dst) else BetterBlockPos(dst.getX(), highestBlock, dst.getZ())
                    val directPath = generateDirectPath(BetterBlockPos(src), newDest, 0, 2)
                    return CompletableFuture.completedFuture(UnpackedSegment(directPath.first().stream(), directPath.second()))
                }
                return CompletableFuture.supplyAsync {
                    val np = blockingPathFind(path[path.size - 1], dst)
                    path.addAll(np.collect())
                    UnpackedSegment(path.stream(), np.isFinished())
                }
            }
            if (dstAboveSupportedHeight) {
                val transition = generateTransitionUp(BetterBlockPos(src), BetterBlockPos(dst))
                val path = transition.first()
                val success = transition.second()
                if (success) {
                    val directPath = generateDirectPath(path[path.size - 1], BetterBlockPos(dst), 0, maxDirectPathSize)
                    path.addAll(directPath.first())
                    return CompletableFuture.completedFuture(UnpackedSegment(path.stream(), directPath.second()))
                }
                return netherCtx.pathFindAsync(src, BetterBlockPos(dst.getX(), highestBlock, dst.getZ()))
            }
            return netherCtx.pathFindAsync(src, dst)
        }
    }
    private fun incompletePathfind(src: BlockPos, dst: BlockPos): CompletableFuture<UnpackedSegment> = CompletableFuture.supplyAsync {
        val packed = blockingPathFind(src, dst)
        UnpackedSegment(packed.collect().stream(), false)
    }
    private fun blockingPathFind(src: BlockPos, dst: BlockPos): UnpackedSegment {
        try { return netherCtx.pathFindAsync(src, dst).get() }
        catch (e: InterruptedException) { Thread.currentThread().interrupt(); throw RuntimeException(e) }
        catch (e: ExecutionException) {
            val cause = e.cause
            if (cause is PathCalculationException) throw cause
            throw RuntimeException(e)
        }
    }
}
