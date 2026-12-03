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
import net.minecraft.world.level.block.Mirror
import java.util.ArrayList

open class MirroredSchematic(private val schematic: ISchematic, private val mirror: Mirror) : ISchematic {
    override fun inSchematic(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean = schematic.inSchematic(mirrorX(x, widthX(), mirror), y, mirrorZ(z, lengthZ(), mirror), mirror(currentState, mirror))
    override fun desiredState(x: Int, y: Int, z: Int, current: BlockState?, approxPlaceable: List<BlockState>?): BlockState? = mirror(schematic.desiredState(mirrorX(x, widthX(), mirror), y, mirrorZ(z, lengthZ(), mirror), mirror(current, mirror), mirror(approxPlaceable, mirror)), mirror)
    override fun reset() = schematic.reset()
    override fun widthX(): Int = schematic.widthX()
    override fun heightY(): Int = schematic.heightY()
    override fun lengthZ(): Int = schematic.lengthZ()
    companion object {
        private fun mirrorX(x: Int, sizeX: Int, mirror: Mirror): Int = when (mirror) {
            Mirror.NONE, Mirror.LEFT_RIGHT -> x
            Mirror.FRONT_BACK -> sizeX - x - 1
        }
        private fun mirrorZ(z: Int, sizeZ: Int, mirror: Mirror): Int = when (mirror) {
            Mirror.NONE, Mirror.FRONT_BACK -> z
            Mirror.LEFT_RIGHT -> sizeZ - z - 1
        }
        private fun mirror(state: BlockState?, mirror: Mirror): BlockState? = state?.mirror(mirror)
        private fun mirror(states: List<BlockState>?, mirror: Mirror): List<BlockState>? {
            if (states == null) return null
            val result = ArrayList<BlockState?>(states.size)
            for (state in states) result.add(mirror(state, mirror))
            @Suppress("UNCHECKED_CAST")
            return result as List<BlockState>
        }
    }
}
