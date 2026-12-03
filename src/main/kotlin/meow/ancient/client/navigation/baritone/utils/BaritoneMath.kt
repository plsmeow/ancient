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

package meow.ancient.client.navigation.baritone.utils

class BaritoneMath private constructor() {
    companion object {
        private const val FLOOR_DOUBLE_D = 1_073_741_824.0
        private const val FLOOR_DOUBLE_I = 1_073_741_824

        @JvmStatic
        fun fastFloor(v: Double): Int = (v + FLOOR_DOUBLE_D).toInt() - FLOOR_DOUBLE_I

        @JvmStatic
        fun fastCeil(v: Double): Int = FLOOR_DOUBLE_I - (FLOOR_DOUBLE_D - v).toInt()
    }
}
