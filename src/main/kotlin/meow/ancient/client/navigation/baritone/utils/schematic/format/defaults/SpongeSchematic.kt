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
import meow.ancient.client.navigation.baritone.utils.type.VarInt
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap
import net.minecraft.core.Holder
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.Identifier
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.Property
import java.util.HashMap
import java.util.Optional
import java.util.regex.Pattern

class SpongeSchematic(nbt: CompoundTag) : StaticSchematic() {
    init {
        x = nbt.getInt("Width").orElse(0)
        y = nbt.getInt("Height").orElse(0)
        z = nbt.getInt("Length").orElse(0)
        states = Array(x) { Array(z) { arrayOfNulls<BlockState>(y) } }

        val palette = Int2ObjectArrayMap<BlockState>()
        val paletteTag = nbt.getCompound("Palette").orElse(CompoundTag())
        for (tag in paletteTag.keySet()) {
            val index = paletteTag.getInt(tag).orElse(0)
            val serializedState = SerializedBlockState.getFromString(tag)
                ?: throw IllegalArgumentException("Unable to parse palette tag")
            val state = serializedState.deserialize()
                ?: throw IllegalArgumentException("Unable to deserialize palette tag")
            palette.put(index, state)
        }

        val rawBlockData = nbt.getByteArray("BlockData").orElseThrow()
        val blockData = IntArray(x * y * z)
        var offset = 0
        for (i in blockData.indices) {
            if (offset >= rawBlockData.size) throw IllegalArgumentException("No remaining bytes in BlockData for complete schematic")
            val varInt = VarInt.read(rawBlockData, offset)
            blockData[i] = varInt.getValue()
            offset += varInt.getSize()
        }

        for (y in 0 until this.y) {
            for (z in 0 until this.z) {
                for (x in 0 until this.x) {
                    val index = (y * this.z + z) * this.x + x
                    val state = palette.get(blockData[index])
                        ?: throw IllegalArgumentException("Invalid Palette Index $index")
                    states!![x][z][y] = state
                }
            }
        }
    }

    private class SerializedBlockState(private val identifier: Identifier, private val properties: Map<String, String>) {
        private var blockState: BlockState? = null

        fun deserialize(): BlockState? {
            if (blockState == null) {
                val block: Block = BuiltInRegistries.BLOCK.get(identifier).map(Holder.Reference<Block>::value).orElse(Blocks.AIR)
                blockState = block.defaultBlockState()
                properties.keys.stream().sorted(String::compareTo).forEachOrdered { key ->
                    val property = block.stateDefinition.getProperty(key)
                    if (property != null) blockState = setPropertyValue(blockState!!, property, properties[key]!!)
                }
            }
            return blockState
        }

        companion object {
            private val REGEX = Pattern.compile("(?<location>(\\w+:)?\\w+)(\\[(?<properties>(\\w+=\\w+,?)+)])?")

            fun getFromString(s: String): SerializedBlockState? {
                val matcher = REGEX.matcher(s)
                if (!matcher.matches()) return null
                return try {
                    val location = matcher.group("location")
                    val properties = matcher.group("properties")
                    val identifier = Identifier.parse(location)
                    val propertiesMap = HashMap<String, String>()
                    if (properties != null) {
                        for (property in properties.split(",")) {
                            val split = property.split("=")
                            propertiesMap[split[0]] = split[1]
                        }
                    }
                    SerializedBlockState(identifier, propertiesMap)
                } catch (e: Exception) {
                    e.printStackTrace()
                    null
                }
            }

            private fun <T : Comparable<T>> setPropertyValue(state: BlockState, property: Property<T>, value: String): BlockState {
                val parsed: Optional<T> = property.getValue(value)
                return if (parsed.isPresent) state.setValue(property, parsed.get())
                else throw IllegalArgumentException("Invalid value for property $property")
            }
        }
    }
}
