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

package meow.ancient.client.navigation.baritone.api.schematic.mask.operator

import meow.ancient.client.navigation.baritone.api.schematic.mask.AbstractMask
import meow.ancient.client.navigation.baritone.api.schematic.mask.Mask
import meow.ancient.client.navigation.baritone.api.schematic.mask.StaticMask
import meow.ancient.client.navigation.baritone.api.utils.BooleanBinaryOperator
import net.minecraft.world.level.block.state.BlockState

class BinaryOperatorMask(private val a: Mask, private val b: Mask, private val operator: BooleanBinaryOperator) : AbstractMask(Math.max(a.widthX(), b.widthX()), Math.max(a.heightY(), b.heightY()), Math.max(a.lengthZ(), b.lengthZ())) {
    override fun partOfMask(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean = operator.applyAsBoolean(partOfMask(a, x, y, z, currentState), partOfMask(b, x, y, z, currentState))
    companion object {
        private fun partOfMask(mask: Mask, x: Int, y: Int, z: Int, currentState: BlockState?): Boolean = x < mask.widthX() && y < mask.heightY() && z < mask.lengthZ() && mask.partOfMask(x, y, z, currentState)
    }
    class Static(private val a: StaticMask, private val b: StaticMask, private val operator: BooleanBinaryOperator) : AbstractMask(Math.max(a.widthX(), b.widthX()), Math.max(a.heightY(), b.heightY()), Math.max(a.lengthZ(), b.lengthZ())), StaticMask {
        override fun partOfMask(x: Int, y: Int, z: Int): Boolean = operator.applyAsBoolean(partOfMask(a, x, y, z), partOfMask(b, x, y, z))
        companion object {
            private fun partOfMask(mask: StaticMask, x: Int, y: Int, z: Int): Boolean = x < mask.widthX() && y < mask.heightY() && z < mask.lengthZ() && mask.partOfMask(x, y, z)
        }
    }
}
