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

import meow.ancient.client.navigation.baritone.api.pathing.movement.ActionCosts
import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil

open class GoalYLevel(@JvmField val level: Int) : Goal, ActionCosts {
    override fun isInGoal(x: Int, y: Int, z: Int): Boolean = y == level
    override fun heuristic(x: Int, y: Int, z: Int): Double = calculate(level, y)
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        return level == (other as GoalYLevel).level
    }
    override fun hashCode(): Int = level * 1271009915
    override fun toString(): String = String.format("GoalYLevel{y=%s}", SettingsUtil.maybeCensor(level))
    companion object {
        @JvmStatic fun calculate(goalY: Int, currentY: Int): Double {
            if (currentY > goalY) return ActionCosts.FALL_N_BLOCKS_COST[2] / 2 * (currentY - goalY)
            if (currentY < goalY) return (goalY - currentY) * ActionCosts.JUMP_ONE_BLOCK_COST
            return 0.0
        }
    }
}
