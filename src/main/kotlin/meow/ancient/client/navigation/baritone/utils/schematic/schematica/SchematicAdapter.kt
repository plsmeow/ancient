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

package meow.ancient.client.navigation.baritone.utils.schematic.schematica

import meow.ancient.client.navigation.baritone.api.schematic.IStaticSchematic
import com.github.lunatrius.schematica.client.world.SchematicWorld
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.state.BlockState

class SchematicAdapter(schematicWorld: SchematicWorld) : IStaticSchematic {
    private val schematic: SchematicWorld = schematicWorld
    override fun desiredState(x: Int, y: Int, z: Int, current: BlockState?, approxPlaceable: List<BlockState>?): BlockState? = getDirect(x, y, z)
    override fun getDirect(x: Int, y: Int, z: Int): BlockState? = schematic.getSchematic().getBlockState(BlockPos(x, y, z))
    override fun widthX(): Int = schematic.getSchematic().getWidth()
    override fun heightY(): Int = schematic.getSchematic().getHeight()
    override fun lengthZ(): Int = schematic.getSchematic().getLength()
}
