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

package meow.ancient.client.navigation.baritone.api.process

import meow.ancient.client.navigation.baritone.api.schematic.ISchematic
import meow.ancient.client.config.ClientStorage
import net.minecraft.core.BlockPos
import net.minecraft.core.Vec3i
import net.minecraft.world.level.block.state.BlockState
import java.io.File
import java.util.Optional

interface IBuilderProcess : IBaritoneProcess {
    fun build(name: String, schematic: ISchematic, origin: Vec3i)
    fun build(name: String, schematic: File, origin: Vec3i): Boolean
    @Deprecated("Deprecated in upstream")
    fun build(schematicFile: String, origin: BlockPos): Boolean {
        val file = File(File(File(ClientStorage.root, "baritone"), "schematics"), schematicFile)
        return build(schematicFile, file, origin)
    }
    fun buildOpenSchematic()
    fun buildOpenLitematic(i: Int)
    fun pause()
    fun isPaused(): Boolean
    fun resume()
    fun clearArea(corner1: BlockPos, corner2: BlockPos)
    fun getApproxPlaceable(): List<BlockState>
    fun getMinLayer(): Optional<Int>
    fun getMaxLayer(): Optional<Int>
}
