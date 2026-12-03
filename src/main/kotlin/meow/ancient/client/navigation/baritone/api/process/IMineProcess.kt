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

import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMeta
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMetaLookup
import net.minecraft.world.level.block.Block

interface IMineProcess : IBaritoneProcess {
    fun mineByName(quantity: Int, vararg blocks: String)
    fun mine(quantity: Int, filter: BlockOptionalMetaLookup?)
    fun mine(filter: BlockOptionalMetaLookup?) = mine(0, filter)
    fun mineByName(vararg blocks: String) = mineByName(0, *blocks)
    fun mine(quantity: Int, vararg boms: BlockOptionalMeta) = mine(quantity, BlockOptionalMetaLookup(*boms))
    fun mine(vararg boms: BlockOptionalMeta) = mine(0, *boms)
    fun mine(quantity: Int, vararg blocks: Block) = mine(quantity, BlockOptionalMetaLookup(*Array(blocks.size) { BlockOptionalMeta(blocks[it]) }))
    fun mine(vararg blocks: Block) = mine(0, *blocks)
    fun cancel() = onLostControl()
}
