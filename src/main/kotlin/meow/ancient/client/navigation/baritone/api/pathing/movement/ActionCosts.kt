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

package meow.ancient.client.navigation.baritone.api.pathing.movement

interface ActionCosts {
    companion object {
        @JvmField val WALK_ONE_BLOCK_COST: Double = 20 / 4.317
        @JvmField val WALK_ONE_IN_WATER_COST: Double = 20 / 2.2
        @JvmField val SWIM_ONE_BLOCK_COST: Double = 20 / 2.86
        @JvmField val WALK_ONE_OVER_SOUL_SAND_COST: Double = WALK_ONE_BLOCK_COST * 2
        @JvmField val LADDER_UP_ONE_COST: Double = 20 / 2.35
        @JvmField val LADDER_DOWN_ONE_COST: Double = 20 / 3.0
        @JvmField val SNEAK_ONE_BLOCK_COST: Double = 20 / 1.3
        @JvmField val SPRINT_ONE_BLOCK_COST: Double = 20 / 5.612
        @JvmField val SPRINT_MULTIPLIER: Double = SPRINT_ONE_BLOCK_COST / WALK_ONE_BLOCK_COST
        @JvmField val WALK_OFF_BLOCK_COST: Double = WALK_ONE_BLOCK_COST * 0.8
        @JvmField val CENTER_AFTER_FALL_COST: Double = WALK_ONE_BLOCK_COST - WALK_OFF_BLOCK_COST
        @JvmField val COST_INF: Double = 1000000.0
        @JvmField val FALL_N_BLOCKS_COST: DoubleArray = generateFallNBlocksCost()
        @JvmField val FALL_1_25_BLOCKS_COST: Double = distanceToTicks(1.25)
        @JvmField val FALL_0_25_BLOCKS_COST: Double = distanceToTicks(0.25)
        @JvmField val JUMP_ONE_BLOCK_COST: Double = FALL_1_25_BLOCKS_COST - FALL_0_25_BLOCKS_COST
        @JvmStatic fun generateFallNBlocksCost(): DoubleArray {
            val costs = DoubleArray(4097)
            var i = 0
            while (i < 4097) { costs[i] = distanceToTicks(i.toDouble()); i++ }
            return costs
        }
        @JvmStatic fun velocity(ticks: Int): Double = (Math.pow(0.98, ticks.toDouble()) - 1) * -3.92
        @JvmStatic fun oldFormula(ticks: Double): Double = -3.92 * (99 - 49.5 * (Math.pow(0.98, ticks) + 1) - ticks)
        @JvmStatic fun distanceToTicks(distance: Double): Double {
            if (distance == 0.0) return 0.0
            var tmpDistance = distance
            var tickCount = 0
            while (true) {
                val fallDistance = velocity(tickCount)
                if (tmpDistance <= fallDistance) return tickCount + tmpDistance / fallDistance
                tmpDistance -= fallDistance
                tickCount++
            }
        }
    }
}
