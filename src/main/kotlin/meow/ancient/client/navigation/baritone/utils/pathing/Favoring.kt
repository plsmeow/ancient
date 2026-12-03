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

import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.pathing.movement.CalculationContext
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext

class Favoring {
    private val favorings: Long2DoubleOpenHashMap

    constructor(ctx: IPlayerContext, previous: IPath?, context: CalculationContext) : this(previous, context) {
        for (avoid in Avoidance.create(ctx)) {
            avoid.applySpherical(favorings)
        }
        meow.ancient.client.navigation.baritone.api.utils.Helper.HELPER.logDebug("Favoring size: ${favorings.size}")
    }

    constructor(previous: IPath?, context: CalculationContext) {
        favorings = Long2DoubleOpenHashMap()
        favorings.defaultReturnValue(1.0)
        val coeff = context.backtrackCostFavoringCoefficient
        if (coeff != 1.0 && previous != null) {
            previous.positions().forEach { pos -> favorings.put(BetterBlockPos.longHash(pos), coeff) }
        }
    }

    fun isEmpty(): Boolean = favorings.isEmpty()

    fun calculate(hash: Long): Double = favorings.get(hash)
}
