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

package meow.ancient.client.navigation.baritone.utils.pathing

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.pathing.path.CutoffPath
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import net.minecraft.core.BlockPos

abstract class PathBase : IPath {
    override fun cutoffAtLoadedChunks(bsi: Any?): PathBase {
        if (!Baritone.settings().cutoffAtLoadBoundary.value) {
            return this
        }
        val loadedChunkInterface = bsi as BlockStateInterface
        for (i in positions().indices) {
            val pos: BlockPos = positions()[i]
            if (!loadedChunkInterface.worldContainsLoadedChunk(pos.x, pos.z)) {
                return CutoffPath(this, i)
            }
        }
        return this
    }

    override fun staticCutoff(destination: Goal?): PathBase {
        val min = BaritoneAPI.getSettings().pathCutoffMinimumLength.value
        if (length() < min) {
            return this
        }
        if (destination == null || destination.isInGoal(getDest())) {
            return this
        }
        val factor = BaritoneAPI.getSettings().pathCutoffFactor.value
        val newLength = ((length() - min) * factor).toInt() + min - 1
        return CutoffPath(this, newLength)
    }
}
