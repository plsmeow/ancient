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

import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.Rotation
import java.util.ArrayList

open class RotatedSchematic(private val schematic: ISchematic, private val rotation: Rotation) : ISchematic {
    private val inverseRotation = rotation.getRotated(rotation).getRotated(rotation)
    override fun inSchematic(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean = schematic.inSchematic(rotateX(x, z, widthX(), lengthZ(), inverseRotation), y, rotateZ(x, z, widthX(), lengthZ(), inverseRotation), rotate(currentState, inverseRotation))
    override fun desiredState(x: Int, y: Int, z: Int, current: BlockState?, approxPlaceable: List<BlockState>?): BlockState? = rotate(schematic.desiredState(rotateX(x, z, widthX(), lengthZ(), inverseRotation), y, rotateZ(x, z, widthX(), lengthZ(), inverseRotation), rotate(current, inverseRotation), rotate(approxPlaceable, inverseRotation)), rotation)
    override fun reset() = schematic.reset()
    override fun widthX(): Int = if (flipsCoordinates(rotation)) schematic.lengthZ() else schematic.widthX()
    override fun heightY(): Int = schematic.heightY()
    override fun lengthZ(): Int = if (flipsCoordinates(rotation)) schematic.widthX() else schematic.lengthZ()
    companion object {
        private fun flipsCoordinates(rotation: Rotation): Boolean = rotation === Rotation.CLOCKWISE_90 || rotation === Rotation.COUNTERCLOCKWISE_90
        private fun rotateX(x: Int, z: Int, sizeX: Int, sizeZ: Int, rotation: Rotation): Int = when (rotation) {
            Rotation.NONE -> x
            Rotation.CLOCKWISE_90 -> sizeZ - z - 1
            Rotation.CLOCKWISE_180 -> sizeX - x - 1
            Rotation.COUNTERCLOCKWISE_90 -> z
        }
        private fun rotateZ(x: Int, z: Int, sizeX: Int, sizeZ: Int, rotation: Rotation): Int = when (rotation) {
            Rotation.NONE -> z
            Rotation.CLOCKWISE_90 -> x
            Rotation.CLOCKWISE_180 -> sizeZ - z - 1
            Rotation.COUNTERCLOCKWISE_90 -> sizeX - x - 1
        }
        private fun rotate(state: BlockState?, rotation: Rotation): BlockState? = state?.rotate(rotation)
        private fun rotate(states: List<BlockState>?, rotation: Rotation): List<BlockState>? {
            if (states == null) return null
            val result = ArrayList<BlockState?>(states.size)
            for (state in states) result.add(rotate(state, rotation))
            @Suppress("UNCHECKED_CAST")
            return result as List<BlockState>
        }
    }
}
