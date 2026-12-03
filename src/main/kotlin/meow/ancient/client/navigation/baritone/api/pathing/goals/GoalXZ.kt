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
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3

open class GoalXZ(private val x: Int, private val z: Int) : Goal {
    constructor(pos: BetterBlockPos) : this(pos.x, pos.z)
    override fun isInGoal(x: Int, y: Int, z: Int): Boolean = x == this.x && z == this.z
    override fun heuristic(x: Int, y: Int, z: Int): Double {
        val xDiff = x - this.x
        val zDiff = z - this.z
        return calculate(xDiff.toDouble(), zDiff.toDouble())
    }
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        other as GoalXZ
        return x == other.x && z == other.z
    }
    override fun hashCode(): Int {
        var hash = 1791873246
        hash = hash * 222601791 + x
        hash = hash * -1331679453 + z
        return hash
    }
    override fun toString(): String = String.format("GoalXZ{x=%s,z=%s}", SettingsUtil.maybeCensor(x), SettingsUtil.maybeCensor(z))
    open fun getX(): Int = x
    open fun getZ(): Int = z
    companion object {
        private val SQRT_2 = Math.sqrt(2.0)
        @JvmStatic fun calculate(xDiff: Double, zDiff: Double): Double {
            val x = Math.abs(xDiff)
            val z = Math.abs(zDiff)
            val straight: Double
            var diagonal: Double
            if (x < z) { straight = z - x; diagonal = x }
            else { straight = x - z; diagonal = z }
            diagonal *= SQRT_2
            return (diagonal + straight) * BaritoneAPI.getSettings().costHeuristic.value
        }
        @JvmStatic fun fromDirection(origin: Vec3, yaw: Float, distance: Double): GoalXZ {
            val theta = Math.toRadians(yaw.toDouble()).toFloat()
            val x = origin.x - Mth.sin(theta.toDouble()) * distance
            val z = origin.z + Mth.cos(theta.toDouble()) * distance
            return GoalXZ(Mth.floor(x), Mth.floor(z))
        }
    }
}
