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

import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMeta
import net.minecraft.world.level.block.state.BlockState

open class FillSchematic(x: Int, y: Int, z: Int, private val bom: BlockOptionalMeta) : AbstractSchematic(x, y, z) {
    constructor(x: Int, y: Int, z: Int, state: BlockState) : this(x, y, z, BlockOptionalMeta(state.block))
    open fun getBom(): BlockOptionalMeta = bom
    override fun desiredState(x: Int, y: Int, z: Int, current: BlockState?, approxPlaceable: List<BlockState>?): BlockState? {
        if (current != null && bom.matches(current)) return current
        for (placeable in approxPlaceable.orEmpty()) if (bom.matches(placeable)) return placeable
        return bom.getAnyBlockState()
    }
}
