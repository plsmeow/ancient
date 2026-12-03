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

package meow.ancient.client.navigation.baritone.api.cache

import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import java.util.Date

open class Waypoint(private val name: String, private val tag: IWaypoint.Tag, private val location: BetterBlockPos, private val creationTimestamp: Long) : IWaypoint {
    constructor(name: String, tag: IWaypoint.Tag, location: BetterBlockPos) : this(name, tag, location, System.currentTimeMillis())
    override fun hashCode(): Int = name.hashCode() xor tag.hashCode() xor location.hashCode() xor java.lang.Long.hashCode(creationTimestamp)
    override fun getName(): String = name
    override fun getTag(): IWaypoint.Tag = tag
    override fun getCreationTimestamp(): Long = creationTimestamp
    override fun getLocation(): BetterBlockPos = location
    override fun toString(): String = String.format("%s %s %s", name, BetterBlockPos.from(location).toString(), Date(creationTimestamp).toString())
    override fun equals(other: Any?): Boolean {
        if (other !is IWaypoint) return false
        return name == other.getName() && tag === other.getTag() && location == other.getLocation()
    }
}
