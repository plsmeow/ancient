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

import net.minecraft.core.Direction
import net.minecraft.world.level.block.state.BlockState

interface ISchematic {
    fun inSchematic(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean = x >= 0 && x < widthX() && y >= 0 && y < heightY() && z >= 0 && z < lengthZ()
    fun size(axis: Direction.Axis): Int = when (axis) {
        Direction.Axis.X -> widthX()
        Direction.Axis.Y -> heightY()
        Direction.Axis.Z -> lengthZ()
    }
    fun desiredState(x: Int, y: Int, z: Int, current: BlockState?, approxPlaceable: List<BlockState>?): BlockState?
    fun reset() {}
    fun widthX(): Int
    fun heightY(): Int
    fun lengthZ(): Int
}
