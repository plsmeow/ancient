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

import net.minecraft.world.level.border.WorldBorder

/**
 * Essentially, a "rule" for the path finder, prevents proposed movements from attempting to venture
 * into the world border, and prevents actual movements from placing blocks in the world border.
 */
class BetterWorldBorder(border: WorldBorder) {
    private val minX = border.minX
    private val maxX = border.maxX
    private val minZ = border.minZ
    private val maxZ = border.maxZ

    fun entirelyContains(x: Int, z: Int): Boolean =
        x + 1 > minX && x < maxX && z + 1 > minZ && z < maxZ

    fun canPlaceAt(x: Int, z: Int): Boolean =
        x > minX && x + 1 < maxX && z > minZ && z + 1 < maxZ
}
