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

import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.movement.IMovement
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.Helper
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.Moves
import meow.ancient.client.navigation.baritone.pathing.path.CutoffPath
import meow.ancient.client.navigation.baritone.utils.pathing.PathBase
import com.google.common.collect.Lists
import java.util.ArrayList
import java.util.Collections

open class Path(realStart: BetterBlockPos, start: PathNode, end: PathNode, private val numNodes: Int,
    private val goal: Goal, private val context: CalculationContext) : PathBase() {
    private val start: BetterBlockPos
    private val end = BetterBlockPos(end.x, end.y, end.z)
    private val path: MutableList<BetterBlockPos>
    private val movements = ArrayList<Movement>()
    private val nodes: MutableList<PathNode>
    @Volatile private var verified = false

    init {
        var current: PathNode? = end
        val tempPath = ArrayList<BetterBlockPos>()
        val tempNodes = ArrayList<PathNode>()
        while (current != null) {
            tempNodes.add(current)
            tempPath.add(BetterBlockPos(current.x, current.y, current.z))
            current = current.previous
        }
        val startNodePos = BetterBlockPos(start.x, start.y, start.z)
        if (!realStart.equals(startNodePos) && start.equals(end)) {
            this.start = realStart
            val fakeNode = PathNode(realStart.x, realStart.y, realStart.z, goal, context.heuristicScale)
            fakeNode.cost = 0.0
            tempNodes.add(fakeNode)
            tempPath.add(realStart)
        } else {
            this.start = startNodePos
        }
        this.path = Lists.reverse(tempPath)
        this.nodes = Lists.reverse(tempNodes)
    }

    override fun getGoal(): Goal = goal

    private fun assembleMovements(): Boolean {
        if (path.isEmpty() || !movements.isEmpty()) throw IllegalStateException("Path must not be empty")
        var i = 0
        while (i < path.size - 1) {
            val cost = nodes[i + 1].cost - nodes[i].cost
            val move = runBackwards(path[i], path[i + 1], cost)
            if (move == null) return true else movements.add(move)
            i++
        }
        return false
    }

    private fun runBackwards(src: BetterBlockPos, dest: BetterBlockPos, cost: Double): Movement? {
        for (moves in Moves.values()) {
            val move = moves.apply0(context, src)
            if (move.getDest().equals(dest)) {
                move.override(Math.min(move.calculateCost(context), cost))
                return move
            }
        }
        Helper.HELPER.logDebug("Movement became impossible during calculation " + src + " " + dest + " " + dest.subtract(src))
        return null
    }

    override fun postProcess(): IPath {
        if (verified) throw IllegalStateException("Path must not be verified twice")
        verified = true
        val failed = assembleMovements()
        movements.forEach { it.checkLoadedChunk(context) }
        if (failed) {
            val res = CutoffPath(this, movements().size)
            if (res.movements().size != movements.size) throw IllegalStateException("Path has wrong size after cutoff")
            return res
        }
        sanityCheck()
        return this
    }

    override fun movements(): List<IMovement> {
        if (!verified) throw IllegalStateException("Path not yet verified")
        return Collections.unmodifiableList(movements)
    }
    override fun positions(): List<BetterBlockPos> = Collections.unmodifiableList(path)
    override fun getNumNodesConsidered(): Int = numNodes
    override fun getSrc(): BetterBlockPos = start
    override fun getDest(): BetterBlockPos = end
}
