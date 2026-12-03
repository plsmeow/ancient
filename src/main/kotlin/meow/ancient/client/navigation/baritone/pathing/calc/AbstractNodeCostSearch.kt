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

package meow.ancient.client.navigation.baritone.pathing.calc

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath
import meow.ancient.client.navigation.baritone.api.pathing.calc.IPathFinder
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.Helper
import meow.ancient.client.navigation.baritone.api.utils.PathCalculationResult
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import java.util.Optional

abstract class AbstractNodeCostSearch(
    @JvmField protected val realStart: BetterBlockPos,
    @JvmField protected val startX: Int,
    @JvmField protected val startY: Int,
    @JvmField protected val startZ: Int,
    @JvmField protected val goal: Goal,
    private val context: CalculationContext
) : IPathFinder, Helper {
    private val cells = Long2ObjectOpenHashMap<Array<PathNode?>>(Baritone.settings().pathingMapDefaultSize.value, Baritone.settings().pathingMapLoadFactor.value)
    private var prevCell: Array<PathNode?>? = null
    private var prevCellKey = Long.MIN_VALUE
    private var numNodesCreated = 0
    @JvmField protected var startNode: PathNode? = null
    @JvmField protected var mostRecentConsidered: PathNode? = null
    @JvmField protected val bestSoFar: Array<PathNode?> = arrayOfNulls(COEFFICIENTS.size)
    @Volatile private var isFinished = false
    @JvmField protected var cancelRequested = false

    open fun cancel() { cancelRequested = true }

    @Synchronized
    override fun calculate(primaryTimeout: Long, failureTimeout: Long): PathCalculationResult {
        if (isFinished) throw IllegalStateException("Path finder cannot be reused!")
        cancelRequested = false
        context.claimSearchCaches()
        try {
            var path = calculate0(primaryTimeout, failureTimeout).map { it.postProcess() }.orElse(null)
            if (cancelRequested) return PathCalculationResult(PathCalculationResult.Type.CANCELLATION)
            if (path == null) return PathCalculationResult(PathCalculationResult.Type.FAILURE)
            var previousLength = path.length()
            path = path.cutoffAtLoadedChunks(context.bsi)
            if (path.length() < previousLength) {
                Helper.HELPER.logDebug("Cutting off path at edge of loaded chunks")
                Helper.HELPER.logDebug("Length decreased by " + (previousLength - path.length()))
            } else {
                Helper.HELPER.logDebug("Path ends within loaded chunks")
            }
            previousLength = path.length()
            path = path.staticCutoff(goal)
            if (path.length() < previousLength) Helper.HELPER.logDebug("Static cutoff " + previousLength + " to " + path.length())
            return if (goal.isInGoal(path.getDest())) PathCalculationResult(PathCalculationResult.Type.SUCCESS_TO_GOAL, path)
            else PathCalculationResult(PathCalculationResult.Type.SUCCESS_SEGMENT, path)
        } catch (e: Exception) {
            Helper.HELPER.logDirect("Pathing exception: " + e)
            e.printStackTrace()
            return PathCalculationResult(PathCalculationResult.Type.EXCEPTION)
        } finally {
            isFinished = true
            context.releaseSearchCaches()
        }
    }

    protected abstract fun calculate0(primaryTimeout: Long, failureTimeout: Long): Optional<IPath>

    protected open fun getDistFromStartSq(n: PathNode): Double {
        val xDiff = n.x - startX
        val yDiff = n.y - startY
        val zDiff = n.z - startZ
        return (xDiff * xDiff + yDiff * yDiff + zDiff * zDiff).toDouble()
    }

    protected open fun getNodeAtPosition(x: Int, y: Int, z: Int, hashCode: Long): PathNode {
        val cellKey = (((x shr CELL_BITS_X) and 0xFFFFFFF).toLong() shl 36) or
            (((z shr CELL_BITS_Z) and 0xFFFFFFF).toLong() shl 8) or
            (((y shr CELL_BITS_Y) and 0xFF).toLong())
        val cell: Array<PathNode?>
        if (cellKey == prevCellKey) {
            cell = prevCell!!
        } else {
            var found = cells.get(cellKey)
            if (found == null) {
                found = arrayOfNulls(CELL_SIZE)
                cells.put(cellKey, found)
            }
            cell = found
            prevCell = cell
            prevCellKey = cellKey
        }
        val index = ((y and ((1 shl CELL_BITS_Y) - 1)) shl (CELL_BITS_X + CELL_BITS_Z)) or
            ((z and ((1 shl CELL_BITS_Z) - 1)) shl CELL_BITS_X) or (x and ((1 shl CELL_BITS_X) - 1))
        var node = cell[index]
        if (node == null) {
            node = PathNode(x, y, z, goal, context.heuristicScale)
            cell[index] = node
            numNodesCreated++
        }
        return node
    }

    override fun pathToMostRecentNodeConsidered(): Optional<IPath> = Optional.ofNullable(mostRecentConsidered).map { node -> Path(realStart, startNode!!, node, 0, goal, context) }
    override fun bestPathSoFar(): Optional<IPath> = bestSoFar(false, 0)

    protected open fun bestSoFar(logInfo: Boolean, numNodes: Int): Optional<IPath> {
        if (startNode == null) return Optional.empty()
        var bestDist = 0.0
        var i = 0
        while (i < COEFFICIENTS.size) {
            val node = bestSoFar[i]
            if (node != null) {
                val dist = getDistFromStartSq(node)
                if (dist > bestDist) bestDist = dist
                if (dist > MIN_DIST_PATH * MIN_DIST_PATH) {
                    if (logInfo) {
                        if (COEFFICIENTS[i] >= 3) {
                            System.out.println("Warning: cost coefficient is greater than three! Probably means that")
                            System.out.println("the path I found is pretty terrible (like sneak-bridging for dozens of blocks)")
                            System.out.println("But I'm going to do it anyway, because yolo")
                        }
                        System.out.println("Path goes for " + Math.sqrt(dist) + " blocks")
                        logDebug("A* cost coefficient " + COEFFICIENTS[i])
                    }
                    return Optional.of(Path(realStart, startNode!!, node, numNodes, goal, context))
                }
            }
            i++
        }
        if (logInfo) {
            logDebug("Even with a cost coefficient of " + COEFFICIENTS[COEFFICIENTS.size - 1] + ", I couldn't get more than " + Math.sqrt(bestDist) + " blocks")
            logDebug("No path found =(")
            logNotification("No path found =(", true)
        }
        return Optional.empty()
    }

    final override fun isFinished(): Boolean = isFinished
    final override fun getGoal(): Goal = goal
    open fun getStart(): BetterBlockPos = BetterBlockPos(startX, startY, startZ)
    protected open fun mapSize(): Int = numNodesCreated

    companion object {
        private const val CELL_BITS_X = 4
        private const val CELL_BITS_Y = 3
        private const val CELL_BITS_Z = 4
        private const val CELL_SIZE = 1 shl (CELL_BITS_X + CELL_BITS_Y + CELL_BITS_Z)
        @JvmField protected val COEFFICIENTS = doubleArrayOf(1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 10.0)
        @JvmField protected val INVERSE_COEFFICIENTS = DoubleArray(COEFFICIENTS.size)
        @JvmField protected val MIN_DIST_PATH = 5.0
        @JvmField protected val MIN_IMPROVEMENT = 0.01
        init {
            var i = 0
            while (i < COEFFICIENTS.size) {
                INVERSE_COEFFICIENTS[i] = 1 / COEFFICIENTS[i]
                i++
            }
        }
    }
}
