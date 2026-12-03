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

package meow.ancient.client.navigation.baritone.api.utils

import java.util.Objects

class Pair<A, B>(private val a: A, private val b: B) {
    fun first(): A = a
    fun second(): B = b

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || other.javaClass != Pair::class.java) return false
        other as Pair<*, *>
        return Objects.equals(a, other.a) && Objects.equals(b, other.b)
    }

    override fun hashCode(): Int = 31 * Objects.hashCode(a) + Objects.hashCode(b)
}
