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

import net.minecraft.core.BlockPos

interface Goal {
    fun isInGoal(x: Int, y: Int, z: Int): Boolean
    fun heuristic(x: Int, y: Int, z: Int): Double
    fun isInGoal(pos: BlockPos): Boolean = isInGoal(pos.x, pos.y, pos.z)
    fun heuristic(pos: BlockPos): Double = heuristic(pos.x, pos.y, pos.z)
    fun heuristic(): Double = 0.0
}
