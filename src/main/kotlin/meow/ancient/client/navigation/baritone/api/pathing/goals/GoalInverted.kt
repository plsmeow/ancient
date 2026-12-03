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

import java.util.Objects

open class GoalInverted(@JvmField val origin: Goal) : Goal {
    override fun isInGoal(x: Int, y: Int, z: Int): Boolean = false
    override fun heuristic(x: Int, y: Int, z: Int): Double = -origin.heuristic(x, y, z)
    override fun heuristic(): Double = Double.NEGATIVE_INFINITY
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        return Objects.equals(origin, (other as GoalInverted).origin)
    }
    override fun hashCode(): Int = origin.hashCode() * 495796690
    override fun toString(): String = String.format("GoalInverted{%s}", origin.toString())
}
