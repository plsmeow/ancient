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

package meow.ancient.client.navigation.baritone.api.event.events

import meow.ancient.client.navigation.baritone.api.event.events.type.EventState

class ChunkEvent(private val state: EventState, private val type: Type, private val x: Int, private val z: Int) {
    fun getState(): EventState = state
    fun getType(): Type = type
    fun getX(): Int = x
    fun getZ(): Int = z
    fun isPostPopulate(): Boolean = state === EventState.POST && type.isPopulate()
    enum class Type {
        LOAD, UNLOAD, POPULATE_FULL, POPULATE_PARTIAL;
        fun isPopulate(): Boolean = this === POPULATE_FULL || this === POPULATE_PARTIAL
    }
}
