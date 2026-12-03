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

package meow.ancient.client.navigation.baritone.process.elytra.pathfinder

class BinaryHeapOpenSet {
    private var array = arrayOfNulls<PathNode>(INITIAL_CAPACITY)
    private var size = 0
    fun getSize(): Int = size
    fun isEmpty(): Boolean = size == 0
    fun insert(value: PathNode) {
        if (size >= array.size - 1) array = array.copyOf(array.size shl 1)
        size++
        value.heapPosition = size
        array[size] = value
        update(value)
    }
    fun update(value: PathNode) {
        var index = value.heapPosition
        var parentIndex = index ushr 1
        val cost = value.combinedCost
        var parentNode = array[parentIndex]
        while (index > 1 && parentNode!!.combinedCost > cost) {
            array[index] = parentNode
            array[parentIndex] = value
            value.heapPosition = parentIndex
            parentNode.heapPosition = index
            index = parentIndex
            parentIndex = index ushr 1
            parentNode = array[parentIndex]
        }
    }
    fun removeLowest(): PathNode {
        if (size == 0) throw IllegalStateException("empty")
        val result = array[1]!!
        val value = array[size]!!
        array[1] = value
        value.heapPosition = 1
        array[size] = null
        size--
        result.heapPosition = -1
        if (size < 2) return result
        var index = 1
        var smallerChild = 2
        val cost = value.combinedCost
        do {
            var smallerChildNode = array[smallerChild]!!
            var smallerChildCost = smallerChildNode.combinedCost
            if (smallerChild < size) {
                val rightChildNode = array[smallerChild + 1]!!
                val rightChildCost = rightChildNode.combinedCost
                if (smallerChildCost > rightChildCost) {
                    smallerChild++
                    smallerChildCost = rightChildCost
                    smallerChildNode = rightChildNode
                }
            }
            if (cost <= smallerChildCost) break
            array[index] = smallerChildNode
            array[smallerChild] = value
            value.heapPosition = smallerChild
            smallerChildNode.heapPosition = index
            index = smallerChild
            smallerChild = smallerChild shl 1
        } while (smallerChild <= size)
        return result
    }
    companion object {
        private const val INITIAL_CAPACITY = 1024
    }
}
