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

import net.minecraft.world.level.block.AirBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.Property
import java.util.HashMap

open class SubstituteSchematic(private val schematic: ISchematic, private val substitutions: Map<Block, List<Block>>) : AbstractSchematic(schematic.widthX(), schematic.heightY(), schematic.lengthZ()) {
    private val blockStateCache = HashMap<BlockState, MutableMap<Block, BlockState>>()
    override fun inSchematic(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean = schematic.inSchematic(x, y, z, currentState)
    override fun desiredState(x: Int, y: Int, z: Int, current: BlockState?, approxPlaceable: List<BlockState>?): BlockState? {
        val desired = schematic.desiredState(x, y, z, current, approxPlaceable)!!
        val desiredBlock = desired.block
        if (!substitutions.containsKey(desiredBlock)) return desired
        val substitutes = substitutions[desiredBlock]!!
        if (substitutes.contains(current!!.block) && current.block !is AirBlock) return withBlock(desired, current.block)
        for (substitute in substitutes) {
            if (substitute is AirBlock) return if (current.block is AirBlock) current else Blocks.AIR.defaultBlockState()
            for (placeable in approxPlaceable!!) {
                if (substitute == placeable.block) return withBlock(desired, placeable.block)
            }
        }
        return substitutes[0].defaultBlockState()
    }
    private fun withBlock(state: BlockState, block: Block): BlockState {
        if (blockStateCache.containsKey(state) && blockStateCache[state]!!.containsKey(block)) return blockStateCache[state]!![block]!!
        val properties = state.properties
        var newState = block.defaultBlockState()
        for (property in properties) {
            try { newState = copySingleProp(state, newState, property) }
            catch (e: IllegalArgumentException) {}
        }
        blockStateCache.computeIfAbsent(state) { HashMap<Block, BlockState>() }[block] = newState
        return newState
    }
    private fun <T : Comparable<T>> copySingleProp(fromState: BlockState, toState: BlockState, prop: Property<T>): BlockState = toState.setValue(prop, fromState.getValue(prop))
}
