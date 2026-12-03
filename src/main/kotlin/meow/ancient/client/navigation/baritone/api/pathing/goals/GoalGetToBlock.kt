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

open class GoalGetToBlock(pos: BlockPos) : Goal, IGoalRenderPos {
    @JvmField val x: Int = pos.x
    @JvmField val y: Int = pos.y
    @JvmField val z: Int = pos.z
    override fun getGoalPos(): BlockPos = BlockPos(x, y, z)
    override fun isInGoal(x: Int, y: Int, z: Int): Boolean {
        val xDiff = x - this.x
        val yDiff = y - this.y
        val zDiff = z - this.z
        return Math.abs(xDiff) + Math.abs(if (yDiff < 0) yDiff + 1 else yDiff) + Math.abs(zDiff) <= 1
    }
    override fun heuristic(x: Int, y: Int, z: Int): Double {
        val xDiff = x - this.x
        val yDiff = y - this.y
        val zDiff = z - this.z
        return GoalBlock.calculate(xDiff.toDouble(), if (yDiff < 0) yDiff + 1 else yDiff, zDiff.toDouble())
    }
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        other as GoalGetToBlock
        return x == other.x && y == other.y && z == other.z
    }
    override fun hashCode(): Int = BetterBlockPos.longHash(x, y, z).toInt() * -49639096
    override fun toString(): String = String.format("GoalGetToBlock{x=%s,y=%s,z=%s}", SettingsUtil.maybeCensor(x), SettingsUtil.maybeCensor(y), SettingsUtil.maybeCensor(z))
}
