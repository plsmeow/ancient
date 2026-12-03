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

package meow.ancient.client.navigation.baritone.process

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import meow.ancient.client.navigation.baritone.utils.BaritoneProcessHelper

open class InventoryPauserProcess(baritone: Baritone) : BaritoneProcessHelper(baritone) {

    @JvmField
    var pauseRequestedLastTick: Boolean = false

    @JvmField
    var safeToCancelLastTick: Boolean = false

    @JvmField
    var ticksOfStationary: Int = 0

    open override fun isActive(): Boolean {
        if (ctx.player() == null || ctx.world() == null) {
            return false
        }
        return true
    }

    private fun motion(): Double {
        return ctx.player()!!.getDeltaMovement().multiply(1.0, 0.0, 1.0).length()
    }

    private fun stationaryNow(): Boolean {
        return motion() < 0.00001
    }

    open fun stationaryForInventoryMove(): Boolean {
        pauseRequestedLastTick = true
        return safeToCancelLastTick && ticksOfStationary > 1
    }

    open override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand {
        //logDebug(pauseRequestedLastTick + " " + safeToCancelLastTick + " " + ticksOfStationary);
        safeToCancelLastTick = isSafeToCancel
        if (pauseRequestedLastTick) {
            pauseRequestedLastTick = false
            if (stationaryNow()) {
                ticksOfStationary++
            }
            return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
        }
        ticksOfStationary = 0
        return PathingCommand(null, PathingCommandType.DEFER)
    }

    open override fun onLostControl() {

    }

    open override fun displayName0(): String {
        return "inventory pauser"
    }

    open override fun priority(): Double {
        return 5.1 // slightly higher than backfill
    }

    open override fun isTemporary(): Boolean {
        return true
    }
}