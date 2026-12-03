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
import it.unimi.dsi.fastutil.doubles.DoubleOpenHashSet
import net.minecraft.core.BlockPos

open class GoalNear(pos: BlockPos, range: Int) : Goal, IGoalRenderPos {
    private val x = pos.x
    private val y = pos.y
    private val z = pos.z
    private val rangeSq = range * range
    override fun isInGoal(x: Int, y: Int, z: Int): Boolean {
        val xDiff = x - this.x
        val yDiff = y - this.y
        val zDiff = z - this.z
        return xDiff * xDiff + yDiff * yDiff + zDiff * zDiff <= rangeSq
    }
    override fun heuristic(x: Int, y: Int, z: Int): Double {
        val xDiff = x - this.x
        val yDiff = y - this.y
        val zDiff = z - this.z
        return GoalBlock.calculate(xDiff.toDouble(), yDiff, zDiff.toDouble())
    }
    override fun heuristic(): Double {
        val range = Math.ceil(Math.sqrt(rangeSq.toDouble())).toInt()
        val maybeAlwaysInside = DoubleOpenHashSet()
        var minOutside = Double.POSITIVE_INFINITY
        var dx = -range
        while (dx <= range) {
            var dy = -range
            while (dy <= range) {
                var dz = -range
                while (dz <= range) {
                    val h = heuristic(x + dx, y + dy, z + dz)
                    if (h < minOutside && isInGoal(x + dx, y + dy, z + dz)) maybeAlwaysInside.add(h)
                    else minOutside = Math.min(minOutside, h)
                    dz++
                }
                dy++
            }
            dx++
        }
        var maxInside = Double.NEGATIVE_INFINITY
        val it = maybeAlwaysInside.iterator()
        while (it.hasNext()) {
            val inside = it.nextDouble()
            if (inside < minOutside) maxInside = Math.max(maxInside, inside)
        }
        return maxInside
    }
    override fun getGoalPos(): BlockPos = BlockPos(x, y, z)
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        other as GoalNear
        return x == other.x && y == other.y && z == other.z && rangeSq == other.rangeSq
    }
    override fun hashCode(): Int = BetterBlockPos.longHash(x, y, z).toInt() + rangeSq
    override fun toString(): String = String.format("GoalNear{x=%s, y=%s, z=%s, rangeSq=%d}", SettingsUtil.maybeCensor(x), SettingsUtil.maybeCensor(y), SettingsUtil.maybeCensor(z), rangeSq)
}
