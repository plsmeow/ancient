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

package meow.ancient.client.navigation.baritone.api.behavior

import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath
import meow.ancient.client.navigation.baritone.api.pathing.calc.IPathFinder
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.path.IPathExecutor
import java.util.Optional

interface IPathingBehavior : IBehavior {
    fun ticksRemainingInSegment(): Optional<Double> = ticksRemainingInSegment(true)
    fun ticksRemainingInSegment(includeCurrentMovement: Boolean): Optional<Double> {
        val current = getCurrent() ?: return Optional.empty()
        val start = if (includeCurrentMovement) current.getPosition() else current.getPosition() + 1
        return Optional.of(current.getPath().ticksRemainingFrom(start))
    }
    fun estimatedTicksToGoal(): Optional<Double>
    fun getGoal(): Goal?
    fun isPathing(): Boolean
    fun hasPath(): Boolean = getCurrent() != null
    fun cancelEverything(): Boolean
    fun forceCancel()
    fun getPath(): Optional<IPath> = Optional.ofNullable(getCurrent()).map(IPathExecutor::getPath)
    fun getInProgress(): Optional<out IPathFinder>
    fun getCurrent(): IPathExecutor?
    fun getNext(): IPathExecutor?
}
