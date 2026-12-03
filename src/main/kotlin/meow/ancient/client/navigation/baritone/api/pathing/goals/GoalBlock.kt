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

import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil
import meow.ancient.client.navigation.baritone.api.utils.interfaces.IGoalRenderPos
import net.minecraft.core.BlockPos

open class GoalBlock(@JvmField val x: Int, @JvmField val y: Int, @JvmField val z: Int) : Goal, IGoalRenderPos {
    constructor(pos: BlockPos) : this(pos.x, pos.y, pos.z)
    override fun isInGoal(x: Int, y: Int, z: Int): Boolean = x == this.x && y == this.y && z == this.z
    override fun heuristic(x: Int, y: Int, z: Int): Double {
        val xDiff = x - this.x
        val yDiff = y - this.y
        val zDiff = z - this.z
        return calculate(xDiff.toDouble(), yDiff, zDiff.toDouble())
    }
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        other as GoalBlock
        return x == other.x && y == other.y && z == other.z
    }
    override fun hashCode(): Int = BetterBlockPos.longHash(x, y, z).toInt() * 905165533
    override fun toString(): String = String.format("GoalBlock{x=%s,y=%s,z=%s}", SettingsUtil.maybeCensor(x), SettingsUtil.maybeCensor(y), SettingsUtil.maybeCensor(z))
    override fun getGoalPos(): BlockPos = BlockPos(x, y, z)
    companion object {
        @JvmStatic fun calculate(xDiff: Double, yDiff: Int, zDiff: Double): Double {
            var heuristic = 0.0
            heuristic += GoalYLevel.calculate(0, yDiff)
            heuristic += GoalXZ.calculate(xDiff, zDiff)
            return heuristic
        }
    }
}
