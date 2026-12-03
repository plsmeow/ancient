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

package meow.ancient.client.navigation.baritone.pathing.precompute

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.utils.accessor.IBlockStateFlags
import meow.ancient.module.modules.movement.NoWebModule
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.InfestedBlock
import net.minecraft.world.level.block.StainedGlassBlock
import net.minecraft.world.level.block.state.BlockState
import java.util.ArrayList
import java.util.concurrent.atomic.AtomicInteger

open class PrecomputedData {
    private val data = IntArray(Block.BLOCK_STATE_REGISTRY.size())
    private val generation = GENERATION.incrementAndGet()
    private val allowWalkOnMagmaBlocks = Baritone.settings().allowWalkOnMagmaBlocks.value
    private val allowVines = Baritone.settings().allowVines.value
    private val assumeWalkOnLava = Baritone.settings().assumeWalkOnLava.value
    private val allowWalkOnBottomSlab = Baritone.settings().allowWalkOnBottomSlab.value
    private val blocksToAvoid: List<Block> = ArrayList(Baritone.settings().blocksToAvoid.value)
    private val blocksToDisallowBreaking: List<Block> = ArrayList(Baritone.settings().blocksToDisallowBreaking.value)
    private val noWeb = NoWebModule.isEnabled()

    private fun matchesCurrentSettings(): Boolean = allowWalkOnMagmaBlocks == Baritone.settings().allowWalkOnMagmaBlocks.value &&
        allowVines == Baritone.settings().allowVines.value && assumeWalkOnLava == Baritone.settings().assumeWalkOnLava.value &&
        allowWalkOnBottomSlab == Baritone.settings().allowWalkOnBottomSlab.value && noWeb == NoWebModule.isEnabled() &&
        blocksToAvoid.equals(Baritone.settings().blocksToAvoid.value) &&
        blocksToDisallowBreaking.equals(Baritone.settings().blocksToDisallowBreaking.value)

    private fun fillData(id: Int, state: BlockState): Int {
        var blockData = 0
        when (MovementHelper.canWalkOnBlockState(state)) {
            Ternary.YES -> blockData = blockData or CAN_WALK_ON_MASK
            Ternary.MAYBE -> blockData = blockData or CAN_WALK_ON_MAYBE_MASK
            else -> {}
        }
        when (MovementHelper.canWalkThroughBlockState(state)) {
            Ternary.YES -> blockData = blockData or CAN_WALK_THROUGH_MASK
            Ternary.MAYBE -> blockData = blockData or CAN_WALK_THROUGH_MAYBE_MASK
            else -> {}
        }
        when (MovementHelper.fullyPassableBlockState(state)) {
            Ternary.YES -> blockData = blockData or FULLY_PASSABLE_MASK
            Ternary.MAYBE -> blockData = blockData or FULLY_PASSABLE_MAYBE_MASK
            else -> {}
        }
        val block = state.getBlock()
        if (block === Blocks.COBWEB) {
            val masks = CAN_WALK_THROUGH_MASK or FULLY_PASSABLE_MASK
            blockData = blockData and masks.inv()
            if (noWeb && !blocksToAvoid.contains(block)) blockData = blockData or masks
        }
        if (MovementHelper.isBlockNormalCube(state) || block === Blocks.GLASS || block is StainedGlassBlock) blockData = blockData or CAN_PLACE_AGAINST_MASK
        if (blocksToDisallowBreaking.contains(block) || block === Blocks.ICE || block is InfestedBlock) blockData = blockData or NEVER_BREAK_MASK
        blockData = blockData or COMPLETED_MASK
        data[id] = blockData
        return blockData
    }

    private fun flags(state: BlockState): Int {
        if (STAMPED_STATES) {
            val stamped = state as IBlockStateFlags
            val word = stamped.`baritone$getPathingFlags`()
            if ((word ushr FLAG_BITS) == generation) return word and FLAG_MASK
            val blockData = flagsFromRegistry(state)
            stamped.`baritone$setPathingFlags`((generation shl FLAG_BITS) or blockData)
            return blockData
        }
        return flagsFromRegistry(state)
    }
    private fun flagsFromRegistry(state: BlockState): Int {
        val id = Block.BLOCK_STATE_REGISTRY.getId(state)
        var blockData = data[id]
        if ((blockData and COMPLETED_MASK) == 0) blockData = fillData(id, state)
        return blockData
    }
    open fun canWalkOn(bsi: BlockStateInterface, x: Int, y: Int, z: Int, state: BlockState): Boolean {
        val blockData = flags(state)
        return if ((blockData and CAN_WALK_ON_MAYBE_MASK) != 0) MovementHelper.canWalkOnPosition(bsi, x, y, z, state) else (blockData and CAN_WALK_ON_MASK) != 0
    }
    open fun canWalkThrough(bsi: BlockStateInterface, x: Int, y: Int, z: Int, state: BlockState): Boolean {
        val blockData = flags(state)
        return if ((blockData and CAN_WALK_THROUGH_MAYBE_MASK) != 0) MovementHelper.canWalkThroughPosition(bsi, x, y, z, state) else (blockData and CAN_WALK_THROUGH_MASK) != 0
    }
    open fun fullyPassable(bsi: BlockStateInterface, x: Int, y: Int, z: Int, state: BlockState): Boolean {
        val blockData = flags(state)
        return if ((blockData and FULLY_PASSABLE_MAYBE_MASK) != 0) MovementHelper.fullyPassablePosition(bsi, x, y, z, state) else (blockData and FULLY_PASSABLE_MASK) != 0
    }
    open fun canPlaceAgainst(bsi: BlockStateInterface, state: BlockState): Boolean = (flags(state) and CAN_PLACE_AGAINST_MASK) != 0
    open fun neverBreak(bsi: BlockStateInterface, state: BlockState): Boolean = (flags(state) and NEVER_BREAK_MASK) != 0

    companion object {
        private const val COMPLETED_MASK = 1
        private const val FULLY_PASSABLE_MAYBE_MASK = 1 shl 1
        private const val FULLY_PASSABLE_MASK = 1 shl 2
        private const val CAN_WALK_THROUGH_MAYBE_MASK = 1 shl 3
        private const val CAN_WALK_THROUGH_MASK = 1 shl 4
        private const val CAN_WALK_ON_MAYBE_MASK = 1 shl 5
        private const val CAN_WALK_ON_MASK = 1 shl 6
        private const val CAN_PLACE_AGAINST_MASK = 1 shl 7
        private const val NEVER_BREAK_MASK = 1 shl 8
        private const val FLAG_BITS = 10
        private const val FLAG_MASK = (1 shl FLAG_BITS) - 1
        private val GENERATION = AtomicInteger()
        private val STAMPED_STATES = Blocks.AIR.defaultBlockState() is IBlockStateFlags
        @Volatile private var shared: PrecomputedData? = null
        @JvmStatic fun forCurrentSettings(): PrecomputedData {
            var s = shared
            if (s == null || !s.matchesCurrentSettings()) { s = PrecomputedData(); shared = s }
            return s
        }
    }
}
