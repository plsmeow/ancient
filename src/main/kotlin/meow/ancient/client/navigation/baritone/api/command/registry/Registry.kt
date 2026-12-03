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

package meow.ancient.client.navigation.baritone.api.command.registry

import java.util.Collections
import java.util.Deque
import java.util.HashSet
import java.util.LinkedList
import java.util.Spliterator
import java.util.Spliterators
import java.util.stream.Stream
import java.util.stream.StreamSupport

open class Registry<V> {
    private val _entries: Deque<V> = LinkedList()
    private val registered: MutableSet<V> = HashSet()
    @JvmField val entries: Collection<V> = Collections.unmodifiableCollection(_entries)

    open fun registered(entry: V): Boolean = registered.contains(entry)

    open fun register(entry: V): Boolean {
        if (!registered(entry)) {
            _entries.addFirst(entry)
            registered.add(entry)
            return true
        }
        return false
    }

    open fun unregister(entry: V) {
        if (!registered(entry)) return
        _entries.remove(entry)
        registered.remove(entry)
    }

    open fun iterator(): MutableIterator<V> = _entries.iterator()
    open fun descendingIterator(): MutableIterator<V> = _entries.descendingIterator()
    open fun stream(): Stream<V> = _entries.stream()
    open fun descendingStream(): Stream<V> = StreamSupport.stream(Spliterators.spliterator(
        descendingIterator(), _entries.size.toLong(), Spliterator.SIZED or Spliterator.SUBSIZED
    ), false)
}
