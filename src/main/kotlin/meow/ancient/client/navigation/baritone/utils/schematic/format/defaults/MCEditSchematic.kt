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

package meow.ancient.client.navigation.baritone.utils.schematic.format.defaults

import meow.ancient.client.navigation.baritone.utils.schematic.StaticSchematic
import net.minecraft.core.Holder
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.Identifier
import net.minecraft.util.datafix.fixes.ItemIdFix
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState

class MCEditSchematic(schematic: CompoundTag) : StaticSchematic() {
    init {
        val type = schematic.getString("Materials").orElseThrow()
        if (type != "Alpha") throw IllegalStateException("bad schematic $type")
        x = schematic.getInt("Width").orElse(0)
        y = schematic.getInt("Height").orElse(0)
        z = schematic.getInt("Length").orElse(0)
        val blocks = schematic.getByteArray("Blocks").orElseThrow()

        var additional: ByteArray? = null
        if (schematic.contains("AddBlocks")) {
            val addBlocks = schematic.getByteArray("AddBlocks").orElseThrow()
            additional = ByteArray(addBlocks.size * 2)
            for (i in addBlocks.indices) {
                additional[i * 2 + 0] = ((addBlocks[i].toInt() shr 4) and 0xF).toByte()
                additional[i * 2 + 1] = ((addBlocks[i].toInt() shr 0) and 0xF).toByte()
            }
        }
        states = Array(x) { Array(z) { arrayOfNulls<BlockState>(y) } }
        for (y in 0 until this.y) {
            for (z in 0 until this.z) {
                for (x in 0 until this.x) {
                    val blockInd = (y * this.z + z) * this.x + x
                    var blockID = blocks[blockInd].toInt() and 0xFF
                    val additionalBlocks = additional
                    if (additionalBlocks != null) blockID = blockID or (additionalBlocks[blockInd].toInt() shl 8)
                    val blockKey = Identifier.tryParse(ItemIdFix.getItem(blockID))
                    val block: Block = if (blockKey == null) Blocks.AIR else BuiltInRegistries.BLOCK.get(blockKey).map(Holder.Reference<Block>::value).orElse(Blocks.AIR)
                    states!![x][z][y] = block.defaultBlockState()
                }
            }
        }
    }
}
