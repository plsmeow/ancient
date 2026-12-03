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
import net.minecraft.world.level.block.state.BlockState

class NotMask(private val source: Mask) : AbstractMask(source.widthX(), source.heightY(), source.lengthZ()) {
    override fun partOfMask(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean = !source.partOfMask(x, y, z, currentState)
    class Static(private val source: StaticMask) : AbstractMask(source.widthX(), source.heightY(), source.lengthZ()), StaticMask {
        override fun partOfMask(x: Int, y: Int, z: Int): Boolean = !source.partOfMask(x, y, z)
    }
}
