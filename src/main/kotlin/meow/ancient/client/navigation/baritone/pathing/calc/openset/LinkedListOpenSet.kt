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

open class LinkedListOpenSet : IOpenSet {
    private var first: Node? = null
    override fun isEmpty(): Boolean = first == null
    override fun insert(pathNode: PathNode) {
        val node = Node()
        node.value = pathNode
        node.nextOpen = first
        first = node
    }
    override fun update(node: PathNode) {}
    override fun removeLowest(): PathNode? {
        if (first == null) return null
        var current = first!!.nextOpen
        if (current == null) {
            val n = first!!
            first = null
            return n.value
        }
        var previous = first!!
        var bestValue = first!!.value!!.combinedCost
        var bestNode = first!!
        var beforeBest: Node? = null
        while (current != null) {
            val comp = current.value!!.combinedCost
            if (comp < bestValue) {
                bestValue = comp
                bestNode = current
                beforeBest = previous
            }
            previous = current
            current = current.nextOpen
        }
        if (beforeBest == null) {
            first = first!!.nextOpen
            bestNode.nextOpen = null
            return bestNode.value
        }
        beforeBest.nextOpen = bestNode.nextOpen
        bestNode.nextOpen = null
        return bestNode.value
    }
    open class Node {
        internal var nextOpen: Node? = null
        internal var value: PathNode? = null
    }
}
