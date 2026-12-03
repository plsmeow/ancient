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

package meow.ancient.client.navigation.baritone.api.schematic.mask

import meow.ancient.client.navigation.baritone.api.schematic.mask.operator.BinaryOperatorMask
import meow.ancient.client.navigation.baritone.api.schematic.mask.operator.NotMask
import meow.ancient.client.navigation.baritone.api.utils.BooleanBinaryOperators
import net.minecraft.world.level.block.state.BlockState

interface StaticMask : Mask {
    fun partOfMask(x: Int, y: Int, z: Int): Boolean
    override fun partOfMask(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean = partOfMask(x, y, z)
    override fun not(): StaticMask = NotMask.Static(this)
    fun union(other: StaticMask): StaticMask = BinaryOperatorMask.Static(this, other, BooleanBinaryOperators.OR)
    fun intersection(other: StaticMask): StaticMask = BinaryOperatorMask.Static(this, other, BooleanBinaryOperators.AND)
    fun xor(other: StaticMask): StaticMask = BinaryOperatorMask.Static(this, other, BooleanBinaryOperators.XOR)
    fun compute(): StaticMask = PreComputedMask(this)
}
