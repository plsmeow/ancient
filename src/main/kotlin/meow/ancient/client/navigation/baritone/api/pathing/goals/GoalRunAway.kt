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

import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil
import it.unimi.dsi.fastutil.doubles.DoubleOpenHashSet
import net.minecraft.core.BlockPos
import java.util.Arrays
import java.util.Objects

open class GoalRunAway private constructor(distance: Double, private val maintainY: Int?, private val from: Array<out BlockPos>, marker: Unit) : Goal {
    private val distanceSq = (distance * distance).toInt()
    init {
        if (from.isEmpty()) throw IllegalArgumentException("Positions to run away from must not be empty")
    }
    constructor(distance: Double, vararg from: BlockPos) : this(distance, null, from, Unit)
    constructor(distance: Double, maintainY: Int?, vararg from: BlockPos) : this(distance, maintainY, from, Unit)
    override fun isInGoal(x: Int, y: Int, z: Int): Boolean {
        if (maintainY != null && maintainY != y) return false
        for (p in from) {
            val diffX = x - p.x
            val diffZ = z - p.z
            val distSq = diffX * diffX + diffZ * diffZ
            if (distSq < distanceSq) return false
        }
        return true
    }
    override fun heuristic(x: Int, y: Int, z: Int): Double {
        var min = Double.MAX_VALUE
        for (p in from) {
            val h = GoalXZ.calculate((p.x - x).toDouble(), (p.z - z).toDouble())
            if (h < min) min = h
        }
        min = -min
        if (maintainY != null) min = min * 0.6 + GoalYLevel.calculate(maintainY, y) * 1.5
        return min
    }
    override fun heuristic(): Double {
        val distance = Math.ceil(Math.sqrt(distanceSq.toDouble())).toInt()
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var minZ = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE
        var maxZ = Int.MIN_VALUE
        for (p in from) {
            minX = Math.min(minX, p.x - distance)
            minY = Math.min(minY, p.y - distance)
            minZ = Math.min(minZ, p.z - distance)
            maxX = Math.max(maxX, p.x + distance)
            maxY = Math.max(maxY, p.y + distance)
            maxZ = Math.max(maxZ, p.z + distance)
        }
        val maybeAlwaysInside = DoubleOpenHashSet()
        var minOutside = Double.POSITIVE_INFINITY
        var x = minX
        while (x <= maxX) {
            var y = minY
            while (y <= maxY) {
                var z = minZ
                while (z <= maxZ) {
                    val h = heuristic(x, y, z)
                    if (h < minOutside && isInGoal(x, y, z)) maybeAlwaysInside.add(h)
                    else minOutside = Math.min(minOutside, h)
                    z++
                }
                y++
            }
            x++
        }
        var maxInside = Double.NEGATIVE_INFINITY
        val it = maybeAlwaysInside.iterator()
        while (it.hasNext()) {
            val inside = it.nextDouble()
            if (inside < minOutside) maxInside = Math.max(maxInside, inside)
        }
        return maxInside
    }
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        other as GoalRunAway
        return distanceSq == other.distanceSq && Arrays.equals(from, other.from) && Objects.equals(maintainY, other.maintainY)
    }
    override fun hashCode(): Int {
        var hash = Arrays.hashCode(from)
        hash = hash * 1196803141 + distanceSq
        if (maintainY != null) hash = hash * -2053788840 + maintainY
        return hash
    }
    override fun toString(): String = if (maintainY != null) String.format("GoalRunAwayFromMaintainY y=%s, %s", SettingsUtil.maybeCensor(maintainY), Arrays.asList(*from)) else "GoalRunAwayFrom" + Arrays.asList(*from)
}
