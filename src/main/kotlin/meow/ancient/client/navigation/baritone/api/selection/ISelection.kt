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

package meow.ancient.client.navigation.baritone.api.selection

import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Vec3i
import net.minecraft.world.phys.AABB

interface ISelection {
    fun pos1(): BetterBlockPos
    fun pos2(): BetterBlockPos
    fun min(): BetterBlockPos
    fun max(): BetterBlockPos
    fun size(): Vec3i
    fun aabb(): AABB
    fun expand(direction: Direction, blocks: Int): ISelection
    fun contract(direction: Direction, blocks: Int): ISelection
    fun shift(direction: Direction, blocks: Int): ISelection
}
