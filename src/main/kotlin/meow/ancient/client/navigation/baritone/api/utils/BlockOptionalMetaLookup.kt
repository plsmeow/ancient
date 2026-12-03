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

package meow.ancient.client.navigation.baritone.api.utils

import com.google.common.collect.ImmutableSet
import meow.ancient.client.navigation.baritone.api.utils.accessor.IItemStack
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import java.util.Arrays
import java.util.HashSet
import java.util.stream.Stream

class BlockOptionalMetaLookup {
    private val blockSet: ImmutableSet<Block>
    private val blockStateSet: ImmutableSet<BlockState>
    private val stackHashes: ImmutableSet<Int>
    private val boms: Array<out BlockOptionalMeta>

    constructor(vararg boms: BlockOptionalMeta) {
        this.boms = boms
        val blocks = HashSet<Block>()
        val blockStates = HashSet<BlockState>()
        val stacks = HashSet<Int>()
        for (bom in boms) {
            blocks.add(bom.getBlock())
            blockStates.addAll(bom.getAllBlockStates())
            stacks.addAll(bom.stackHashes())
        }
        blockSet = ImmutableSet.copyOf(blocks)
        blockStateSet = ImmutableSet.copyOf(blockStates)
        stackHashes = ImmutableSet.copyOf(stacks)
    }
    constructor(boms: List<BlockOptionalMeta>, considerSilkTouch: Boolean?) : this(*boms.stream()
        .map { BlockOptionalMeta(it, java.lang.Boolean.TRUE == considerSilkTouch) }
        .toArray { size -> arrayOfNulls<BlockOptionalMeta>(size) } as Array<BlockOptionalMeta>)
    constructor(vararg blocks: Block) : this(*Stream.of(*blocks).map(::BlockOptionalMeta).toArray { size -> arrayOfNulls<BlockOptionalMeta>(size) } as Array<BlockOptionalMeta>)
    constructor(blocks: List<Block>) : this(*blocks.stream().map(::BlockOptionalMeta).toArray { size -> arrayOfNulls<BlockOptionalMeta>(size) } as Array<BlockOptionalMeta>)
    constructor(vararg blocks: String) : this(*Stream.of(*blocks).map(::BlockOptionalMeta).toArray { size -> arrayOfNulls<BlockOptionalMeta>(size) } as Array<BlockOptionalMeta>)

    fun has(block: Block): Boolean = blockSet.contains(block)
    fun has(state: BlockState): Boolean = blockStateSet.contains(state)
    fun has(stack: ItemStack): Boolean {
        var hash = (stack as IItemStack).getBaritoneHash()
        hash -= stack.damageValue
        return stackHashes.contains(hash)
    }
    fun blocks(): List<BlockOptionalMeta> = Arrays.asList(*boms)
    override fun toString(): String = String.format("BlockOptionalMetaLookup{%s}", Arrays.toString(boms))
}
