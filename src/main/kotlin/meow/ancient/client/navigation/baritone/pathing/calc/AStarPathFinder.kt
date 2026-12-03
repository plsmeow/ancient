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
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil
import meow.ancient.client.navigation.baritone.pathing.calc.openset.BinaryHeapOpenSet
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.Moves
import meow.ancient.client.navigation.baritone.utils.pathing.Favoring
import meow.ancient.client.navigation.baritone.utils.pathing.MutableMoveResult
import java.util.Optional

class AStarPathFinder(realStart: BetterBlockPos, startX: Int, startY: Int, startZ: Int, goal: Goal,
    private val favoring: Favoring, private val calcContext: CalculationContext
) : AbstractNodeCostSearch(realStart, startX, startY, startZ, goal, calcContext) {
    @JvmField var numNodesConsidered: Int = 0
    @JvmField var numMovementsConsidered: Int = 0

    override fun calculate0(primaryTimeout: Long, failureTimeout: Long): Optional<IPath> {
        val minY = calcContext.minY
        val maxY = calcContext.maxY
        val start = getNodeAtPosition(startX, startY, startZ, BetterBlockPos.longHash(startX, startY, startZ))
        startNode = start
        start.cost = 0.0
        start.combinedCost = start.estimatedCostToGoal
        val openSet = BinaryHeapOpenSet()
        openSet.insert(start)
        val bestHeuristicSoFar = DoubleArray(COEFFICIENTS.size)
        var i = 0
        while (i < bestHeuristicSoFar.size) {
            bestHeuristicSoFar[i] = start.estimatedCostToGoal
            bestSoFar[i] = start
            i++
        }
        val res = MutableMoveResult()
        val worldBorder = calcContext.worldBorder
        val startTime = System.currentTimeMillis()
        val slowPath = Baritone.settings().slowPath.value
        if (slowPath) logDebug("slowPath is on, path timeout will be " + Baritone.settings().slowPathTimeoutMS.value + "ms instead of " + primaryTimeout + "ms")
        val primaryTimeoutTime = startTime + if (slowPath) Baritone.settings().slowPathTimeoutMS.value else primaryTimeout
        val failureTimeoutTime = startTime + if (slowPath) Baritone.settings().slowPathTimeoutMS.value else failureTimeout
        var failing = true
        var numNodes = 0
        var numMovementsConsidered = 0
        var numEmptyChunk = 0
        val isFavoring = !favoring.isEmpty()
        val timeCheckInterval = 1 shl 6
        val pathingMaxChunkBorderFetch = Baritone.settings().pathingMaxChunkBorderFetch.value
        val minimumImprovement = if (Baritone.settings().minimumImprovementRepropagation.value) MIN_IMPROVEMENT else 0.0
        val allMoves = Moves.values()
        while (!openSet.isEmpty() && numEmptyChunk < pathingMaxChunkBorderFetch && !cancelRequested) {
            if ((numNodes and (timeCheckInterval - 1)) == 0) {
                val now = System.currentTimeMillis()
                if (now - failureTimeoutTime >= 0 || (!failing && now - primaryTimeoutTime >= 0)) break
            }
            if (slowPath) {
                try { Thread.sleep(Baritone.settings().slowPathTimeDelayMS.value) } catch (ignored: InterruptedException) {}
            }
            val currentNode = openSet.removeLowest()
            mostRecentConsidered = currentNode
            numNodes++
            if (goal.isInGoal(currentNode.x, currentNode.y, currentNode.z)) {
                this.numNodesConsidered = numNodes
                this.numMovementsConsidered = numMovementsConsidered
                logDebug("Took " + (System.currentTimeMillis() - startTime) + "ms, " + numMovementsConsidered + " movements considered")
                return Optional.of(Path(realStart, start, currentNode, numNodes, goal, calcContext))
            }
            for (moves in allMoves) {
                val newX = currentNode.x + moves.xOffset
                val newZ = currentNode.z + moves.zOffset
                if (((newX shr 4) != (currentNode.x shr 4) || (newZ shr 4) != (currentNode.z shr 4)) && !calcContext.isLoaded(newX, newZ)) {
                    if (!moves.dynamicXZ) numEmptyChunk++
                    continue
                }
                if (!moves.dynamicXZ && !worldBorder.entirelyContains(newX, newZ)) continue
                if (currentNode.y + moves.yOffset > maxY || currentNode.y + moves.yOffset < minY) continue
                res.reset()
                moves.apply(calcContext, currentNode.x, currentNode.y, currentNode.z, res)
                numMovementsConsidered++
                var actionCost = res.cost
                if (actionCost >= ActionCosts.COST_INF) continue
                if (actionCost <= 0 || java.lang.Double.isNaN(actionCost)) {
                    throw IllegalStateException(String.format("%s from %s %s %s calculated implausible cost %s", moves,
                        SettingsUtil.maybeCensor(currentNode.x), SettingsUtil.maybeCensor(currentNode.y), SettingsUtil.maybeCensor(currentNode.z), actionCost))
                }
                if (moves.dynamicXZ && !worldBorder.entirelyContains(res.x, res.z)) continue
                if (!moves.dynamicXZ && (res.x != newX || res.z != newZ)) {
                    throw IllegalStateException(String.format("%s from %s %s %s ended at x z %s %s instead of %s %s", moves,
                        SettingsUtil.maybeCensor(currentNode.x), SettingsUtil.maybeCensor(currentNode.y), SettingsUtil.maybeCensor(currentNode.z),
                        SettingsUtil.maybeCensor(res.x), SettingsUtil.maybeCensor(res.z), SettingsUtil.maybeCensor(newX), SettingsUtil.maybeCensor(newZ)))
                }
                if (!moves.dynamicY && res.y != currentNode.y + moves.yOffset) {
                    throw IllegalStateException(String.format("%s from %s %s %s ended at y %s instead of %s", moves,
                        SettingsUtil.maybeCensor(currentNode.x), SettingsUtil.maybeCensor(currentNode.y), SettingsUtil.maybeCensor(currentNode.z),
                        SettingsUtil.maybeCensor(res.y), SettingsUtil.maybeCensor(currentNode.y + moves.yOffset)))
                }
                val hashCode = BetterBlockPos.longHash(res.x, res.y, res.z)
                val neighbor = getNodeAtPosition(res.x, res.y, res.z, hashCode)
                if (isFavoring) {
                    if (neighbor.favor == 0.0) neighbor.favor = favoring.calculate(hashCode)
                    actionCost *= neighbor.favor
                }
                val tentativeCost = currentNode.cost + actionCost
                if (neighbor.cost - tentativeCost > minimumImprovement) {
                    neighbor.previous = currentNode
                    neighbor.cost = tentativeCost
                    neighbor.combinedCost = tentativeCost + neighbor.estimatedCostToGoal
                    if (neighbor.isOpen()) openSet.update(neighbor) else openSet.insert(neighbor)
                    i = 0
                    while (i < COEFFICIENTS.size) {
                        val heuristic = neighbor.estimatedCostToGoal + neighbor.cost * INVERSE_COEFFICIENTS[i]
                        if (bestHeuristicSoFar[i] - heuristic > minimumImprovement) {
                            bestHeuristicSoFar[i] = heuristic
                            bestSoFar[i] = neighbor
                            if (failing && getDistFromStartSq(neighbor) > MIN_DIST_PATH * MIN_DIST_PATH) failing = false
                        }
                        i++
                    }
                }
            }
        }
        this.numNodesConsidered = numNodes
        this.numMovementsConsidered = numMovementsConsidered
        if (cancelRequested) return Optional.empty()
        System.out.println("$numMovementsConsidered movements considered")
        System.out.println("Open set size: " + openSet.size())
        System.out.println("PathNode map size: " + mapSize())
        System.out.println((numNodes * 1.0 / ((System.currentTimeMillis() - startTime) / 1000F)).toInt().toString() + " nodes per second")
        val result = bestSoFar(true, numNodes)
        if (result.isPresent) logDebug("Took " + (System.currentTimeMillis() - startTime) + "ms, " + numMovementsConsidered + " movements considered")
        return result
    }
}
