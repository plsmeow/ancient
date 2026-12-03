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

package meow.ancient.client.navigation.baritone.utils.schematic

import meow.ancient.client.navigation.baritone.api.schematic.AbstractSchematic
import meow.ancient.client.navigation.baritone.api.schematic.IStaticSchematic
import net.minecraft.world.level.block.state.BlockState

open class StaticSchematic : AbstractSchematic, IStaticSchematic {
    @JvmField protected var states: Array<Array<Array<BlockState?>>>? = null

    constructor() : super()

    @Suppress("UNCHECKED_CAST")
    constructor(states: Array<out Array<out Array<out BlockState?>>>) : super() {
        this.states = states as Array<Array<Array<BlockState?>>>
        val empty = states.isEmpty() || states[0].isEmpty() || states[0][0].isEmpty()
        this.x = if (empty) 0 else states.size
        this.z = if (empty) 0 else states[0].size
        this.y = if (empty) 0 else states[0][0].size
    }

    override fun desiredState(x: Int, y: Int, z: Int, current: BlockState?, approxPlaceable: List<BlockState>?): BlockState? = states!![x][z][y]
    override fun getDirect(x: Int, y: Int, z: Int): BlockState? = states!![x][z][y]
    override fun getColumn(x: Int, z: Int): Array<BlockState?> = states!![x][z]
}
