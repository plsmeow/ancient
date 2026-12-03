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

package meow.ancient.client.navigation.baritone.api.schematic

import meow.ancient.client.navigation.baritone.api.schematic.mask.Mask
import net.minecraft.world.level.block.state.BlockState

abstract class MaskSchematic(private val schematic: ISchematic) : AbstractSchematic(schematic.widthX(), schematic.heightY(), schematic.lengthZ()) {
    protected abstract fun partOfMask(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean
    override fun inSchematic(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean = schematic.inSchematic(x, y, z, currentState) && partOfMask(x, y, z, currentState)
    override fun desiredState(x: Int, y: Int, z: Int, current: BlockState?, approxPlaceable: List<BlockState>?): BlockState? = schematic.desiredState(x, y, z, current, approxPlaceable)
    companion object {
        @JvmStatic fun create(schematic: ISchematic, function: Mask): MaskSchematic = object : MaskSchematic(schematic) {
            override fun partOfMask(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean = function.partOfMask(x, y, z, currentState)
        }
    }
}
