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

import net.minecraft.core.BlockPos

class PathNode(@JvmField val pos: NodePos, goal: BlockPos) {
    @JvmField val estimatedCostToGoal: Double = heuristic(pos, goal)
    @JvmField var cost: Double = COST_INF
    @JvmField var combinedCost: Double = 0.0
    @JvmField var previous: PathNode? = null
    @JvmField var heapPosition: Int = -1
    fun isOpen(): Boolean = heapPosition != -1
    companion object {
        const val COST_INF: Double = 1000000.0
        @JvmStatic private fun heuristic(pos: NodePos, goal: BlockPos): Double =
            Math.sqrt(pos.centerDistSqr(goal)) - (pos.size.width() * 4)
    }
}
