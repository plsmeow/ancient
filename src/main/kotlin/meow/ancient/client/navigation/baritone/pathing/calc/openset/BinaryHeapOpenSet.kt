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

package meow.ancient.client.navigation.baritone.pathing.calc.openset

import meow.ancient.client.navigation.baritone.pathing.calc.PathNode
import java.util.Arrays

public final class BinaryHeapOpenSet : IOpenSet {
    private var array: Array<PathNode?>
    private var keys: DoubleArray
    private var size: Int

    public constructor() : this(INITIAL_CAPACITY)

    public constructor(size: Int) {
        this.size = 0
        this.array = arrayOfNulls(size)
        this.keys = DoubleArray(size)
    }

    public fun size(): Int {
        return size
    }

    override fun insert(value: PathNode) {
        if (size >= array.size - 1) {
            array = Arrays.copyOf(array, array.size shl 1)
            keys = Arrays.copyOf(keys, keys.size shl 1)
        }
        size++
        siftUp(size, value, value.combinedCost)
    }

    override fun update(`val`: PathNode) {
        siftUp(`val`.heapPosition, `val`, `val`.combinedCost)
    }

    private fun siftUp(index: Int, `val`: PathNode, cost: Double) {
        val array = this.array
        val keys = this.keys
        var index = index
        var parentInd = index ushr 1
        while (index > 1 && keys[parentInd] > cost) {
            val parentNode = array[parentInd]!!
            array[index] = parentNode
            keys[index] = keys[parentInd]
            parentNode.heapPosition = index
            index = parentInd
            parentInd = index ushr 1
        }
        array[index] = `val`
        keys[index] = cost
        `val`.heapPosition = index
    }

    override fun isEmpty(): Boolean {
        return size == 0
    }

    override fun removeLowest(): PathNode {
        if (size == 0) {
            throw IllegalStateException("Cannot remove from empty heap")
        }
        val array = this.array
        val keys = this.keys
        val result = array[1]!!
        result.heapPosition = -1
        val `val` = array[size]!!
        val cost = keys[size]
        array[size] = null
        size--
        if (size == 0) {
            return result
        }
        var index = 1
        var child = 2
        while (child <= size) {
            var childCost = keys[child]
            if (child < size && keys[child + 1] < childCost) {
                child++
                childCost = keys[child]
            }
            if (cost <= childCost) {
                break
            }
            val childNode = array[child]!!
            array[index] = childNode
            keys[index] = childCost
            childNode.heapPosition = index
            index = child
            child = index shl 1
        }
        array[index] = `val`
        keys[index] = cost
        `val`.heapPosition = index
        return result
    }

    private companion object {
        const val INITIAL_CAPACITY: Int = 1024
    }
}