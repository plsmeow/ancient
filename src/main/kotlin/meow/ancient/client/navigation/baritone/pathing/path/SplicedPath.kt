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

package meow.ancient.client.navigation.baritone.pathing.path

import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.movement.IMovement
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.utils.pathing.PathBase
import java.util.ArrayList
import java.util.Collections
import java.util.HashSet
import java.util.Optional

open class SplicedPath private constructor(
    private val path: List<BetterBlockPos>,
    private val movements: List<IMovement>,
    private val numNodes: Int,
    private val goal: Goal
) : PathBase() {
    init {
        sanityCheck()
    }

    override fun getGoal(): Goal = goal
    override fun movements(): List<IMovement> = Collections.unmodifiableList(movements)
    override fun positions(): List<BetterBlockPos> = Collections.unmodifiableList(path)
    override fun getNumNodesConsidered(): Int = numNodes
    override fun length(): Int = path.size

    companion object {
        @JvmStatic
        fun trySplice(first: IPath?, second: IPath?, allowOverlapCutoff: Boolean): Optional<SplicedPath> {
            if (second == null || first == null) return Optional.empty()
            if (first.getDest() != second.getSrc()) return Optional.empty()
            val secondPos = HashSet(second.positions())
            var firstPositionInSecond = -1
            var i = 0
            while (i < first.length() - 1) {
                if (secondPos.contains(first.positions()[i])) {
                    firstPositionInSecond = i
                    break
                }
                i++
            }
            if (firstPositionInSecond != -1) {
                if (!allowOverlapCutoff) return Optional.empty()
            } else {
                firstPositionInSecond = first.length() - 1
            }
            val positionInSecond = second.positions().indexOf(first.positions()[firstPositionInSecond])
            if (!allowOverlapCutoff && positionInSecond != 0) {
                throw IllegalStateException("Paths to be spliced are overlapping incorrectly")
            }
            val positions = ArrayList<BetterBlockPos>()
            val movements = ArrayList<IMovement>()
            positions.addAll(first.positions().subList(0, firstPositionInSecond + 1))
            movements.addAll(first.movements().subList(0, firstPositionInSecond))
            positions.addAll(second.positions().subList(positionInSecond + 1, second.length()))
            movements.addAll(second.movements().subList(positionInSecond, second.length() - 1))
            return Optional.of(SplicedPath(positions, movements, first.getNumNodesConsidered() + second.getNumNodesConsidered(), first.getGoal()))
        }
    }
}
