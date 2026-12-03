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
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import java.util.ArrayDeque
import java.util.ArrayList
import java.util.Collections
import java.util.HashMap
import java.util.HashSet
import java.util.concurrent.ForkJoinTask

/**
 * A pathfinder and raytracer for flying the Nether by elytra: babbaj's nether-pathfinder
 * (https://github.com/babbaj/nether-pathfinder), which Baritone loaded as a native library
 * through JNI, in plain Java. Each class is the C++ file of the same name, ported one for one,
 * and the tests hold the terrain generator and the raytracer to the native library's own
 * recorded answers over a few hundred generated chunks and a few thousand rays. The only
 * Minecraft in here is BlockPos, Direction, Vec3 and Mth; the seam is
 * {@link meow.ancient.client.navigation.baritone.process.elytra.NetherPathfinderContext}, which packs the game's chunks into
 * {@link meow.ancient.client.navigation.baritone.process.elytra.pathfinder.Chunk}s and asks
 * {@link meow.ancient.client.navigation.baritone.process.elytra.pathfinder.NetherPathfinder} for paths and lines of sight.
 * The port was written for babbaj/nether-pathfinder#31.
 */
class PathFinder private constructor() {
    class Path(@JvmField val type: Type, @JvmField val start: BlockPos, @JvmField val goal: BlockPos, @JvmField val blocks: MutableList<BlockPos>) {
        enum class Type { SEGMENT, FINISHED }
        fun getEndPos(): BlockPos = if (blocks.isNotEmpty()) blocks[blocks.size - 1] else start
    }
    private interface Callback {
        fun accept(neighbor: NodePos, chunk: Chunk, fromCaller: Boolean)
    }
    private class Search(@JvmField val goalCenter: BlockPos, @JvmField val startCenter: BlockPos, @JvmField val fakeChunkCost: Double, private val searchHeight: Int) : Callback {
        @JvmField val map: MutableMap<NodePos, PathNode> = HashMap()
        @JvmField val openSet = BinaryHeapOpenSet()
        @JvmField var currentNode: PathNode? = null
        @JvmField var bestSoFar: PathNode? = null
        @JvmField var bestHeuristicSoFar = 0.0
        @JvmField var failing = true
        override fun accept(neighbor: NodePos, chunk: Chunk, fromCaller: Boolean) {
            if (!isInBounds(searchHeight, neighbor.minY())) return
            val neighborNode = getNodeAtPosition(map, neighbor, goalCenter)
            val cost = if (fromCaller) 1.0 else fakeChunkCost
            val tentativeCost = currentNode!!.cost + cost
            if (neighborNode.cost - tentativeCost > MIN_IMPROVEMENT) {
                neighborNode.previous = currentNode
                neighborNode.cost = tentativeCost
                neighborNode.combinedCost = tentativeCost + neighborNode.estimatedCostToGoal
                if (neighborNode.isOpen()) openSet.update(neighborNode) else openSet.insert(neighborNode)
                val heuristic = neighborNode.combinedCost
                if (bestHeuristicSoFar - heuristic > MIN_IMPROVEMENT) {
                    bestHeuristicSoFar = heuristic
                    bestSoFar = neighborNode
                    if (failing && neighbor.centerDistSqr(startCenter) > MIN_DIST_PATH * MIN_DIST_PATH) failing = false
                }
            }
        }
    }
    companion object {
        const val MIN_DIST_PATH = 5.0
        private const val MIN_IMPROVEMENT = 0.01
        private val ALL_FACES = arrayOf(Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)
        private val NEIGHBOUR_OFFSETS = intArrayOf(0, -1, 0, 1, 1, 0, -1, 0)
        @JvmStatic private fun getNodeAtPosition(map: MutableMap<NodePos, PathNode>, pos: NodePos, goal: BlockPos): PathNode {
            var node = map[pos]
            if (node == null) {
                node = PathNode(pos, goal)
                map[pos] = node
            }
            return node
        }
        @JvmStatic private fun createPath(end: PathNode, startPos: BlockPos, goal: BlockPos, type: Path.Type, searchHeight: Int): Path {
            val blocks = ArrayList<BlockPos>()
            var current: PathNode? = end
            while (current != null) {
                blocks.add(current.pos.absolutePosCenter(searchHeight))
                current = current.previous
            }
            Collections.reverse(blocks)
            return Path(type, startPos, goal, blocks)
        }
        @JvmStatic fun isInBounds(worldHeight: Int, y: Int): Boolean = y >= 0 && y < worldHeight
        @JvmStatic private fun closeToGoal(node: NodePos, goal: BlockPos): Boolean = node.centerDistSqr(goal) <= 16 * 16
        @JvmStatic private fun inGoal(node: NodePos, goal: BlockPos): Boolean {
            if (!closeToGoal(node, goal)) return false
            val x = node.minX()
            val y = node.minY()
            val z = node.minZ()
            val w = node.size.width()
            return goal.getX() >= x && goal.getX() <= x + w && goal.getY() >= y && goal.getY() <= y + w && goal.getZ() >= z && goal.getZ() <= z + w
        }
        @JvmStatic private fun bestPathSoFar(end: PathNode, startPos: BlockPos, goal: BlockPos, searchHeight: Int): Path? {
            val distSq = end.pos.centerDistSqr(startPos)
            if (distSq > MIN_DIST_PATH * MIN_DIST_PATH) return createPath(end, startPos, goal, Path.Type.SEGMENT, searchHeight)
            return null
        }
        @JvmStatic private fun forEachSubCube(chunk: Chunk, fromCaller: Boolean, x0: Int, y0: Int, z0: Int, face: Direction, sz: Size, minSize: Size, callback: Callback) {
            var x = x0
            var y = y0
            var z = z0
            val w = sz.width()
            var ax = 0; var ay = 0; var az = 0; var bx = 0; var by = 0; var bz = 0
            when (face) {
                Direction.UP -> { ax = w; bz = w }
                Direction.DOWN -> { y += w; ax = w; bz = w }
                Direction.NORTH -> { z += w; ax = w; by = w }
                Direction.SOUTH -> { ax = w; by = w }
                Direction.EAST -> { az = w; by = w }
                else -> { x += w; az = w; by = w }
            }
            forEachNeighborInCube(chunk, fromCaller, NodePos(sz, x, y, z), face, sz, false, minSize, callback)
            forEachNeighborInCube(chunk, fromCaller, NodePos(sz, x + ax, y + ay, z + az), face, sz, false, minSize, callback)
            forEachNeighborInCube(chunk, fromCaller, NodePos(sz, x + bx, y + by, z + bz), face, sz, false, minSize, callback)
            forEachNeighborInCube(chunk, fromCaller, NodePos(sz, x + ax + bx, y + ay + by, z + az + bz), face, sz, false, minSize, callback)
        }
        @JvmStatic private fun forEachNeighborInCube(chunk: Chunk, fromCaller: Boolean, neighborNode: NodePos, face: Direction, size: Size, sizeChange: Boolean, minSize: Size, callback: Callback) {
            if (sizeChange) { callback.accept(neighborNode, chunk, fromCaller); return }
            val x = neighborNode.minX(); val y = neighborNode.minY(); val z = neighborNode.minZ()
            if (chunk.isEmpty(size, x and 15, y, z and 15)) { callback.accept(neighborNode, chunk, fromCaller); return }
            if (size !== Size.X1) {
                val nextSize = size.smaller()
                if (nextSize.ordinal < minSize.ordinal) return
                forEachSubCube(chunk, fromCaller, x, y, z, face, nextSize, minSize, callback)
            }
        }
        @JvmStatic private fun growThenIterate(chunk: Chunk, fromCaller: Boolean, pos: NodePos, face: Direction, minSize: Size, callback: Callback) {
            val originalSize = pos.size
            val x = pos.minX(); val y = pos.minY(); val z = pos.minZ()
            var s = originalSize
            while (true) {
                if (s === Size.X16 || !chunk.isEmpty(s.larger(), x and 15, y, z and 15)) {
                    forEachNeighborInCube(chunk, fromCaller, NodePos(s, x, y, z), face, s, originalSize !== s, minSize, callback)
                    return
                }
                s = s.larger()
            }
        }
        @JvmStatic fun findPathSegment(ctx: NetherPathfinder, start: NodePos, goal: NodePos, x4Min: Boolean, timeoutMs: Int, airIfFake: Boolean, fakeChunkCost: Double): Path? {
            if (!isInBounds(ctx.searchHeight, start.minY()) || !isInBounds(ctx.searchHeight, goal.minY())) {
                throw IllegalArgumentException("start or goal is out of bounds")
            }
            val useAir = airIfFake || !ctx.canGenerate()
            val fakeChunkMode = if (useAir) NetherPathfinder.CacheMiss.AIR else NetherPathfinder.CacheMiss.GENERATE
            val minSize = if (x4Min) Size.X4 else Size.X2
            val height = ctx.searchHeight
            val goalCenter = goal.absolutePosCenter(height)
            val startCenter = start.absolutePosCenter(height)
            val s = Search(goalCenter, startCenter, fakeChunkCost, height)
            val doneFull = LongOpenHashSet()
            val startNode = getNodeAtPosition(s.map, start, BlockPos(goal.minX(), goal.minY(), goal.minZ()))
            ctx.tryLoadRegion(start.minX() shr 4, start.minZ() shr 4)
            var lastRegion = NetherPathfinder.key(start.minX() shr 9, start.minZ() shr 9)
            startNode.cost = 0.0
            startNode.combinedCost = startNode.estimatedCostToGoal
            s.openSet.insert(startNode)
            ctx.getRealChunkFromCacheOrFakeChunkMaybeGen(start.minX() shr 4, start.minZ() shr 4, fakeChunkMode)
            s.bestSoFar = startNode
            s.bestHeuristicSoFar = startNode.estimatedCostToGoal
            val startTime = System.currentTimeMillis()
            val primaryTimeoutTime = startTime + 500L
            val timeout = if (timeoutMs != 0) timeoutMs.toLong() else 30_000L
            val failureTimeout = startTime + timeout
            var timeDoingIO = 0L
            var numNodes = 0
            var fakeChunkVisits = 0
            while (!s.openSet.isEmpty()) {
                if ((numNodes and 63) == 0) {
                    val now = System.currentTimeMillis() - timeDoingIO
                    if (now >= failureTimeout || (!s.failing && now >= primaryTimeoutTime)) break
                    else if (ctx.isCancelled()) return null
                }
                numNodes++
                val currentNode = s.openSet.removeLowest()
                s.currentNode = currentNode
                if (inGoal(currentNode.pos, goalCenter)) return createPath(currentNode, startCenter, goalCenter, Path.Type.FINISHED, height)
                val pos = currentNode.pos
                val size = pos.size
                val x = pos.minX(); val y = pos.minY(); val z = pos.minZ()
                val w = size.width()
                val cx = x shr 4; val cz = z shr 4
                val currentChunk = ctx.getChunkOrAir(cx, cz)
                if (!currentChunk.fromCaller) fakeChunkVisits++ else fakeChunkVisits = 0
                if (fakeChunkVisits >= 100 && useAir) return bestPathSoFar(s.bestSoFar!!, startCenter, goalCenter, height)
                if (!useAir && doneFull.add(NetherPathfinder.key(cx, cz))) generateMissingNeighbours(ctx, cx, cz)
                for (face in ALL_FACES) {
                    val nx = x + face.getStepX() * w
                    val ny = y + face.getStepY() * w
                    val nz = z + face.getStepZ() * w
                    if (face === Direction.UP || face === Direction.DOWN) {
                        if (!isInBounds(height, ny)) continue
                    }
                    val neighborCx = nx shr 4; val neighborCz = nz shr 4
                    val region = NetherPathfinder.key(neighborCx shr 5, neighborCz shr 5)
                    if (region != lastRegion) {
                        timeDoingIO += ctx.tryLoadRegion(neighborCx, neighborCz)
                        lastRegion = region
                    }
                    val entry = if (neighborCx == cx && neighborCz == cz) currentChunk else ctx.getChunkOrAir(neighborCx, neighborCz)
                    growThenIterate(entry.chunk, entry.fromCaller, NodePos(size, nx, ny, nz), face, minSize, s)
                }
            }
            return bestPathSoFar(s.bestSoFar!!, startCenter, goalCenter, height)
        }
        @JvmStatic private fun generateMissingNeighbours(ctx: NetherPathfinder, cx: Int, cz: Int) {
            var missing: MutableList<ForkJoinTask<*>>? = null
            var i = 0
            while (i < NEIGHBOUR_OFFSETS.size) {
                val nx = cx + NEIGHBOUR_OFFSETS[i]
                val nz = cz + NEIGHBOUR_OFFSETS[i + 1]
                i += 2
                if (ctx.hasChunk(nx, nz)) continue
                if (missing == null) missing = ArrayList(4)
                missing.add(ForkJoinTask.adapt(Runnable { ctx.getOrGenChunk(nx, nz) }))
            }
            if (missing != null) ForkJoinTask.invokeAll(missing)
        }
        @JvmStatic fun findPathFull(ctx: NetherPathfinder, start: NodePos, goal: NodePos, fakeChunkCost: Double): Path? {
            if (!isInBounds(ctx.searchHeight, start.minY())) throw IllegalArgumentException("start is out of bounds")
            if (!isInBounds(ctx.searchHeight, goal.minY())) throw IllegalArgumentException("goal is out of bounds")
            val segments = ArrayList<Path>()
            while (true) {
                val lastPathEnd = if (segments.isNotEmpty()) {
                    val lastEnd = segments[segments.size - 1].getEndPos()
                    NodePos(Size.X2, lastEnd.getX(), lastEnd.getY(), lastEnd.getZ())
                } else start
                val path = findPathSegment(ctx, lastPathEnd, goal, true, 0, false, fakeChunkCost)
                if (path == null) {
                    if (ctx.clearCancelled()) return null
                    break
                }
                val end = path.getEndPos()
                ctx.cullFarChunks(end.getX() shr 4, end.getZ() shr 4, 200)
                segments.add(path)
                if (path.type === Path.Type.FINISHED) break
            }
            if (segments.isEmpty()) return null
            val blocks = ArrayList<BlockPos>()
            for (segment in segments) blocks.addAll(segment.blocks)
            val first = segments[0]
            return Path(segments[segments.size - 1].type, first.start, first.goal, blocks)
        }
        @JvmStatic fun findAir(ctx: NetherPathfinder, size: Size, x: Int, y: Int, z: Int, airIfFake: Boolean): NodePos {
            val height = ctx.searchHeight
            if (!isInBounds(height, y)) throw IllegalArgumentException("position is out of bounds: $x, $y, $z")
            val start = NodePos(size, x, y, z)
            val queue = ArrayDeque<NodePos>()
            val visited = HashSet<NodePos>()
            queue.add(start)
            visited.add(start)
            val w = size.width()
            while (!queue.isEmpty()) {
                if (Thread.currentThread().isInterrupted) throw java.util.concurrent.CancellationException()
                val node = queue.poll()
                val nx = node.minX(); val ny = node.minY(); val nz = node.minZ()
                if (isInBounds(height, ny)) {
                    val chunk = if (airIfFake) ctx.getChunkOrAir(nx shr 4, nz shr 4).chunk else ctx.getOrGenChunk(nx shr 4, nz shr 4)
                    if (chunk.isEmpty(size, nx and 15, ny, nz and 15)) return node
                    push(queue, visited, NodePos(size, nx - w, ny, nz))
                    push(queue, visited, NodePos(size, nx + w, ny, nz))
                    push(queue, visited, NodePos(size, nx, ny, nz - w))
                    push(queue, visited, NodePos(size, nx, ny, nz + w))
                    push(queue, visited, NodePos(size, nx, ny + w, nz))
                    push(queue, visited, NodePos(size, nx, ny - w, nz))
                }
            }
            throw IllegalStateException("no air anywhere around $x, $y, $z")
        }
        @JvmStatic private fun push(queue: ArrayDeque<NodePos>, visited: MutableSet<NodePos>, pos: NodePos) {
            if (visited.add(pos)) queue.add(pos)
        }
    }
}
