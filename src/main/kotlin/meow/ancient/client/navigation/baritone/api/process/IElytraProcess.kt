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

import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import net.minecraft.core.BlockPos

interface IElytraProcess : IBaritoneProcess {
    fun repackChunks()
    fun currentDestination(): BlockPos?
    fun getPath(): List<BetterBlockPos>?
    fun pathTo(destination: BlockPos)
    fun pathTo(destination: Goal?)
    fun resetState()
    fun isLoaded(): Boolean
    fun isSafeToCancel(): Boolean
}
