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

interface IBaritoneProcess {
    fun isActive(): Boolean
    fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand?
    fun isTemporary(): Boolean
    fun onLostControl()
    fun priority(): Double = DEFAULT_PRIORITY
    fun displayName(): String = if (!isActive()) "INACTIVE" else displayName0()
    fun displayName0(): String
    companion object {
        const val DEFAULT_PRIORITY: Double = -1.0
    }
}
