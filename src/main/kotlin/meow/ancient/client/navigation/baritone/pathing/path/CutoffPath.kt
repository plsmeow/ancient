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
import java.util.Collections

open class CutoffPath(prev: IPath, firstPositionToInclude: Int, lastPositionToInclude: Int) : PathBase() {
    private val path = prev.positions().subList(firstPositionToInclude, lastPositionToInclude + 1)
    private val movements = prev.movements().subList(firstPositionToInclude, lastPositionToInclude)
    private val numNodes = prev.getNumNodesConsidered()
    private val goal = prev.getGoal()

    init {
        sanityCheck()
    }

    constructor(prev: IPath, lastPositionToInclude: Int) : this(prev, 0, lastPositionToInclude)

    override fun getGoal(): Goal = goal
    override fun movements(): List<IMovement> = Collections.unmodifiableList(movements)
    override fun positions(): List<BetterBlockPos> = Collections.unmodifiableList(path)
    override fun getNumNodesConsidered(): Int = numNodes
}
