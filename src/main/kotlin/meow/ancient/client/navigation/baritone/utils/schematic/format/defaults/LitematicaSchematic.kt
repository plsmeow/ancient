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

import meow.ancient.client.navigation.baritone.api.schematic.CompositeSchematic
import meow.ancient.client.navigation.baritone.api.schematic.IStaticSchematic
import meow.ancient.client.navigation.baritone.utils.schematic.StaticSchematic
import net.minecraft.core.Holder
import net.minecraft.core.Vec3i
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.resources.Identifier
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.Property
import org.apache.commons.lang3.Validate
import java.util.Collections
import java.util.Optional

class LitematicaSchematic(nbt: CompoundTag) : CompositeSchematic(0, 0, 0), IStaticSchematic {
    init {
        fillInSchematic(nbt)
    }

    private fun fillInSchematic(nbt: CompoundTag) {
        val offsetMinCorner = Vec3i(getMinOfSchematic(nbt, "x"), getMinOfSchematic(nbt, "y"), getMinOfSchematic(nbt, "z"))
        for (subReg in getRegions(nbt)) {
            val usedBlockTypes = subReg.getListOrEmpty("BlockStatePalette")
            val blockList = getBlockList(usedBlockTypes)
            val bitsPerBlock = getBitsPerBlock(usedBlockTypes.size)
            val regionVolume = getVolume(subReg)
            val blockStateArray = subReg.getLongArray("BlockStates").orElse(longArrayOf())
            val bitArray = LitematicaBitArray(bitsPerBlock, regionVolume, blockStateArray)
            writeSubregionIntoSchematic(subReg, offsetMinCorner, blockList, bitArray)
        }
    }

    private fun writeSubregionIntoSchematic(subReg: CompoundTag, offsetMinCorner: Vec3i, blockList: Array<BlockState>, bitArray: LitematicaBitArray) {
        val offsetX = getMinOfSubregion(subReg, "x") - offsetMinCorner.x
        val offsetY = getMinOfSubregion(subReg, "y") - offsetMinCorner.y
        val offsetZ = getMinOfSubregion(subReg, "z") - offsetMinCorner.z
        val size = subReg.getCompound("Size").orElse(CompoundTag())
        val sizeX = Math.abs(size.getInt("x").orElse(0))
        val sizeY = Math.abs(size.getInt("y").orElse(0))
        val sizeZ = Math.abs(size.getInt("z").orElse(0))
        val states = Array(sizeX) { Array(sizeZ) { arrayOfNulls<BlockState>(sizeY) } }
        var index = 0
        for (y in 0 until sizeY) {
            for (z in 0 until sizeZ) {
                for (x in 0 until sizeX) {
                    states[x][z][y] = blockList[bitArray.getAt(index.toLong())]
                    index++
                }
            }
        }
        put(StaticSchematic(states), offsetX, offsetY, offsetZ)
    }

    override fun getDirect(x: Int, y: Int, z: Int): BlockState? = desiredState(x, y, z, null, Collections.emptyList())

    private open class LitematicaBitArray(bitsPerEntryIn: Int, arraySizeIn: Long, longArrayIn: LongArray?) {
        private val longArray: LongArray
        private val bitsPerEntry: Int = bitsPerEntryIn
        private val maxEntryValue: Long = (1L shl bitsPerEntryIn) - 1L
        private val arraySize: Long = arraySizeIn

        init {
            Validate.inclusiveBetween(1L, 32L, bitsPerEntryIn.toLong())
            longArray = longArrayIn ?: LongArray((roundUp(arraySizeIn * bitsPerEntryIn.toLong(), 64L) / 64L).toInt())
        }

        open fun getAt(index: Long): Int {
            Validate.inclusiveBetween(0L, arraySize - 1L, index)
            val startOffset = index * bitsPerEntry.toLong()
            val startArrIndex = (startOffset shr 6).toInt()
            val endArrIndex = (((index + 1L) * bitsPerEntry.toLong() - 1L) shr 6).toInt()
            val startBitOffset = (startOffset and 0x3F).toInt()
            return if (startArrIndex == endArrIndex) {
                (longArray[startArrIndex] ushr startBitOffset and maxEntryValue).toInt()
            } else {
                val endOffset = 64 - startBitOffset
                ((longArray[startArrIndex] ushr startBitOffset or (longArray[endArrIndex] shl endOffset)) and maxEntryValue).toInt()
            }
        }

        open fun size(): Long = arraySize

        companion object {
            @JvmStatic
            fun roundUp(number: Long, interval: Long): Long {
                var sign = 1
                if (interval == 0L) return 0L
                if (number == 0L) return interval
                if (number < 0L) sign = -1
                val i = number % (interval * sign)
                return if (i == 0L) number else number + interval * sign - i
            }
        }
    }

    companion object {
        private fun getRegions(nbt: CompoundTag): Array<CompoundTag> = nbt.getCompound("Regions")
            .map { regions -> regions.values().filterIsInstance<CompoundTag>().toTypedArray() }
            .orElse(emptyArray())

        private fun getMinOfSubregion(subReg: CompoundTag, axis: String): Int {
            val a = subReg.getCompound("Position").flatMap { it.getInt(axis) }.orElse(0)
            val b = subReg.getCompound("Size").flatMap { it.getInt(axis) }.orElse(0)
            return Math.min(a, a + b + 1)
        }

        private fun getBlockList(blockStatePalette: ListTag): Array<BlockState> {
            val blockList = arrayOfNulls<BlockState>(blockStatePalette.size)
            for (i in 0 until blockStatePalette.size) {
                val tag = blockStatePalette.get(i) as CompoundTag
                val blockKey = Identifier.tryParse(tag.getString("Name").orElse(""))
                val block: Block = if (blockKey == null) Blocks.AIR else BuiltInRegistries.BLOCK.get(blockKey).map(Holder.Reference<Block>::value).orElse(Blocks.AIR)
                val properties = tag.getCompound("Properties").orElse(CompoundTag())
                blockList[i] = getBlockState(block, properties)
            }
            @Suppress("UNCHECKED_CAST")
            return blockList as Array<BlockState>
        }

        private fun getBlockState(block: Block, properties: CompoundTag): BlockState {
            var blockState = block.defaultBlockState()
            for (key in properties.keySet()) {
                val property = block.stateDefinition.getProperty(key)
                val propertyValue = properties.getString(key).orElse(null)
                if (property != null) blockState = setPropertyValue(blockState, property, propertyValue)
            }
            return blockState
        }

        private fun <T : Comparable<T>> setPropertyValue(state: BlockState, property: Property<T>, value: String?): BlockState {
            val parsed: Optional<T> = property.getValue(value!!)
            return if (parsed.isPresent) state.setValue(property, parsed.get())
            else throw IllegalArgumentException("Invalid value for property $property")
        }

        private fun getBitsPerBlock(amountOfBlockTypes: Int): Int = Math.max(2.0, Math.ceil(Math.log(amountOfBlockTypes.toDouble()) / Math.log(2.0))).toInt()

        private fun getVolume(subReg: CompoundTag): Long {
            val size = subReg.getCompound("Size").orElse(CompoundTag())
            return Math.abs(size.getInt("x").orElse(0) * size.getInt("y").orElse(0) * size.getInt("z").orElse(0)).toLong()
        }

        private fun getMinOfSchematic(nbt: CompoundTag, axis: String): Int {
            var min = Int.MAX_VALUE
            for (subReg in getRegions(nbt)) min = Math.min(min, getMinOfSubregion(subReg, axis))
            return min
        }
    }
}
