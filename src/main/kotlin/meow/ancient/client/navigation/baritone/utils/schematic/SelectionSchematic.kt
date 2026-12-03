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

package meow.ancient.client.navigation.baritone.utils.schematic

import meow.ancient.client.navigation.baritone.api.schematic.ISchematic
import meow.ancient.client.navigation.baritone.api.schematic.MaskSchematic
import meow.ancient.client.navigation.baritone.api.selection.ISelection
import net.minecraft.core.Direction
import net.minecraft.core.Vec3i
import net.minecraft.world.level.block.state.BlockState

open class SelectionSchematic(schematic: ISchematic, origin: Vec3i, selections: Array<ISelection>) : MaskSchematic(schematic) {
    private val selections: Array<ISelection> = Array(selections.size) { i ->
        selections[i].shift(Direction.WEST, origin.x).shift(Direction.DOWN, origin.y).shift(Direction.NORTH, origin.z)
    }

    override fun partOfMask(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean {
        for (selection in selections) {
            if (x >= selection.min().x && y >= selection.min().y && z >= selection.min().z &&
                x <= selection.max().x && y <= selection.max().y && z <= selection.max().z
            ) return true
        }
        return false
    }
}
