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

package meow.ancient.client.navigation.baritone.utils.pathing

/**
 * @author Brady
 * @since 8/4/2018
 */
enum class PathingBlockType(private val encodedBits: Int) {
    AIR(0b00),
    WATER(0b01),
    AVOID(0b10),
    SOLID(0b11);

    private val bits = booleanArrayOf(
        encodedBits and 0b10 != 0,
        encodedBits and 0b01 != 0
    )

    fun getBits(): BooleanArray = bits

    companion object {
        @JvmStatic
        fun fromBits(b1: Boolean, b2: Boolean): PathingBlockType =
            if (b1) if (b2) SOLID else AVOID else if (b2) WATER else AIR
    }
}
