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
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction

open class GoalStrictDirection(origin: BlockPos, direction: Direction) : Goal {
    @JvmField val x: Int = origin.x
    @JvmField val y: Int = origin.y
    @JvmField val z: Int = origin.z
    @JvmField val dx: Int = direction.stepX
    @JvmField val dz: Int = direction.stepZ
    init { if (dx == 0 && dz == 0) throw IllegalArgumentException(direction.toString() + "") }
    override fun isInGoal(x: Int, y: Int, z: Int): Boolean = false
    override fun heuristic(x: Int, y: Int, z: Int): Double {
        val distanceFromStartInDesiredDirection = (x - this.x) * dx + (z - this.z) * dz
        val distanceFromStartInIncorrectDirection = Math.abs((x - this.x) * dz) + Math.abs((z - this.z) * dx)
        val verticalDistanceFromStart = Math.abs(y - this.y)
        var heuristic = (-distanceFromStartInDesiredDirection * 100).toDouble()
        heuristic += distanceFromStartInIncorrectDirection * 1000
        heuristic += verticalDistanceFromStart * 1000
        return heuristic
    }
    override fun heuristic(): Double = Double.NEGATIVE_INFINITY
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        other as GoalStrictDirection
        return x == other.x && y == other.y && z == other.z && dx == other.dx && dz == other.dz
    }
    override fun hashCode(): Int {
        var hash = BetterBlockPos.longHash(x, y, z).toInt()
        hash = hash * 630627507 + dx
        hash = hash * -283028380 + dz
        return hash
    }
    override fun toString(): String = String.format("GoalStrictDirection{x=%s, y=%s, z=%s, dx=%s, dz=%s}", SettingsUtil.maybeCensor(x), SettingsUtil.maybeCensor(y), SettingsUtil.maybeCensor(z), SettingsUtil.maybeCensor(dx), SettingsUtil.maybeCensor(dz))
}
