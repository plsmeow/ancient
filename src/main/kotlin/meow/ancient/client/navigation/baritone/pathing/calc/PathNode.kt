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

import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil

class PathNode @JvmOverloads constructor(@JvmField val x: Int, @JvmField val y: Int, @JvmField val z: Int, goal: Goal, heuristicScale: Double = 1.0) {
    @JvmField val estimatedCostToGoal: Double = goal.heuristic(x, y, z) * heuristicScale
    @JvmField var cost: Double = ActionCosts.COST_INF
    @JvmField var combinedCost: Double = 0.0
    @JvmField var previous: PathNode? = null
    @JvmField var heapPosition: Int = -1
    @JvmField var favor: Double = 0.0

    init {
        if (java.lang.Double.isNaN(estimatedCostToGoal)) {
            throw IllegalStateException(String.format("%s calculated implausible heuristic NaN at %s %s %s", goal,
                SettingsUtil.maybeCensor(x), SettingsUtil.maybeCensor(y), SettingsUtil.maybeCensor(z)))
        }
    }

    fun isOpen(): Boolean = heapPosition != -1
    override fun hashCode(): Int = BetterBlockPos.longHash(x, y, z).toInt()
    override fun equals(obj: Any?): Boolean {
        val other = obj as PathNode?
        return x == other!!.x && y == other.y && z == other.z
    }
}
