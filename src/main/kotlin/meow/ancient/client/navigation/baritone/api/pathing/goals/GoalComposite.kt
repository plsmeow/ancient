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

package meow.ancient.client.navigation.baritone.api.pathing.goals

import java.util.Arrays

open class GoalComposite(inputGoals: Array<out Goal>?) : Goal {
    @Suppress("UNCHECKED_CAST") private val goals: Array<Goal>? = inputGoals as Array<Goal>?
    override fun isInGoal(x: Int, y: Int, z: Int): Boolean {
        for (goal in goals!!) if (goal.isInGoal(x, y, z)) return true
        return false
    }
    override fun heuristic(x: Int, y: Int, z: Int): Double {
        var min = Double.MAX_VALUE
        for (goal in goals!!) min = Math.min(min, goal.heuristic(x, y, z))
        return min
    }
    override fun heuristic(): Double {
        var min = Double.MAX_VALUE
        for (goal in goals!!) min = Math.min(min, goal.heuristic())
        return min
    }
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        return Arrays.equals(goals, (other as GoalComposite).goals)
    }
    override fun hashCode(): Int = Arrays.hashCode(goals)
    override fun toString(): String = "GoalComposite" + Arrays.toString(goals)
    open fun goals(): Array<Goal>? = goals
}
