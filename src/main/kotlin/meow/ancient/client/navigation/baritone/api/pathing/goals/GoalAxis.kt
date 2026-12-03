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

import meow.ancient.client.navigation.baritone.api.BaritoneAPI

open class GoalAxis : Goal {
    override fun isInGoal(x: Int, y: Int, z: Int): Boolean = y == BaritoneAPI.getSettings().axisHeight.value && (x == 0 || z == 0 || Math.abs(x) == Math.abs(z))
    override fun heuristic(x: Int, y: Int, z: Int): Double {
        val absX = Math.abs(x)
        val absZ = Math.abs(z)
        val shrt = Math.min(absX, absZ)
        val lng = Math.max(absX, absZ)
        val diff = lng - shrt
        val flatAxisDistance = Math.min(absX.toDouble(), Math.min(absZ.toDouble(), diff * SQRT_2_OVER_2))
        return flatAxisDistance * BaritoneAPI.getSettings().costHeuristic.value + GoalYLevel.calculate(BaritoneAPI.getSettings().axisHeight.value, y)
    }
    override fun equals(other: Any?): Boolean = other != null && other.javaClass == GoalAxis::class.java
    override fun hashCode(): Int = 201385781
    override fun toString(): String = "GoalAxis"
    companion object { private val SQRT_2_OVER_2 = Math.sqrt(2.0) / 2 }
}
