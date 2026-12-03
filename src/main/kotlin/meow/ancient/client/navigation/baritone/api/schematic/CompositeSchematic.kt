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

import java.util.ArrayList
import net.minecraft.world.level.block.state.BlockState

open class CompositeSchematic(x: Int, y: Int, z: Int) : AbstractSchematic(x, y, z) {
    private val schematics = ArrayList<CompositeSchematicEntry>()
    private lateinit var schematicArr: Array<CompositeSchematicEntry>
    init { recalcArr() }
    private fun recalcArr() {
        schematicArr = schematics.toTypedArray()
        for (entry in schematicArr) {
            this.x = Math.max(this.x, entry.x + entry.schematic.widthX())
            this.y = Math.max(this.y, entry.y + entry.schematic.heightY())
            this.z = Math.max(this.z, entry.z + entry.schematic.lengthZ())
        }
    }
    open fun put(extra: ISchematic, x: Int, y: Int, z: Int) {
        schematics.add(CompositeSchematicEntry(extra, x, y, z))
        recalcArr()
    }
    private fun getSchematic(x: Int, y: Int, z: Int, currentState: BlockState?): CompositeSchematicEntry? {
        for (entry in schematicArr) {
            if (x >= entry.x && y >= entry.y && z >= entry.z && entry.schematic.inSchematic(x - entry.x, y - entry.y, z - entry.z, currentState)) return entry
        }
        return null
    }
    override fun inSchematic(x: Int, y: Int, z: Int, currentState: BlockState?): Boolean {
        val entry = getSchematic(x, y, z, currentState)
        return entry != null && entry.schematic.inSchematic(x - entry.x, y - entry.y, z - entry.z, currentState)
    }
    override fun desiredState(x: Int, y: Int, z: Int, current: BlockState?, approxPlaceable: List<BlockState>?): BlockState? {
        val entry = getSchematic(x, y, z, current) ?: throw IllegalStateException("couldn't find schematic for this position")
        return entry.schematic.desiredState(x - entry.x, y - entry.y, z - entry.z, current, approxPlaceable)
    }
    override fun reset() { for (entry in schematicArr) entry.schematic.reset() }
}
