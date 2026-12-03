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

package meow.ancient.client.navigation.baritone.api.pathing.calc

import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.movement.IMovement
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import java.util.HashSet

interface IPath {
    fun movements(): List<IMovement>
    fun positions(): List<BetterBlockPos>
    fun postProcess(): IPath = throw UnsupportedOperationException()
    fun length(): Int = positions().size
    fun getGoal(): Goal
    fun getNumNodesConsidered(): Int
    fun getSrc(): BetterBlockPos = positions()[0]
    fun getDest(): BetterBlockPos {
        val pos = positions()
        return pos[pos.size - 1]
    }
    fun ticksRemainingFrom(pathPosition: Int): Double {
        var sum = 0.0
        val movements = movements()
        var i = pathPosition
        while (i < movements.size) {
            sum += movements[i].getCost()
            i++
        }
        return sum
    }
    fun cutoffAtLoadedChunks(bsi: Any?): IPath = throw UnsupportedOperationException()
    fun staticCutoff(destination: Goal?): IPath = throw UnsupportedOperationException()
    fun sanityCheck() {
        val path = positions()
        val movements = movements()
        if (getSrc() != path[0]) throw IllegalStateException("Start node does not equal first path element")
        if (getDest() != path[path.size - 1]) throw IllegalStateException("End node does not equal last path element")
        if (path.size != movements.size + 1) throw IllegalStateException("Size of path array is unexpected")
        val seenSoFar = HashSet<BetterBlockPos>()
        var i = 0
        while (i < path.size - 1) {
            val src = path[i]
            val dest = path[i + 1]
            val movement = movements[i]
            if (src != movement.getSrc()) throw IllegalStateException("Path source is not equal to the movement source")
            if (dest != movement.getDest()) throw IllegalStateException("Path destination is not equal to the movement destination")
            if (seenSoFar.contains(src)) throw IllegalStateException("Path doubles back on itself, making a loop")
            seenSoFar.add(src)
            i++
        }
    }
}
