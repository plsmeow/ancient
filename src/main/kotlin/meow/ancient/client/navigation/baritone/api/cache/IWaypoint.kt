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
import java.util.Arrays
import java.util.Collections
import java.util.HashSet

interface IWaypoint {
    fun getName(): String
    fun getTag(): Tag
    fun getCreationTimestamp(): Long
    fun getLocation(): BetterBlockPos
    enum class Tag(vararg aliases: String) {
        HOME("home", "base"), DEATH("death"), BED("bed", "spawn"), USER("user");
        @Suppress("UNCHECKED_CAST") @JvmField val names: Array<String> = aliases as Array<String>
        fun getName(): String = names[0]
        companion object {
            private val TAG_LIST: List<Tag> = Collections.unmodifiableList(Arrays.asList(*values()))
            @JvmStatic fun getByName(name: String?): Tag? {
                for (action in values()) for (alias in action.names) if (alias.equals(name, ignoreCase = true)) return action
                return null
            }
            @JvmStatic fun getAllNames(): Array<String> {
                val names = HashSet<String>()
                for (tag in values()) names.addAll(Arrays.asList(*tag.names))
                return names.toTypedArray()
            }
        }
    }
}
