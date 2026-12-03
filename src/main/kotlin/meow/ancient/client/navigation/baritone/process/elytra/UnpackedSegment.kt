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

package meow.ancient.client.navigation.baritone.process.elytra

import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.process.elytra.pathfinder.PathSegment
import java.util.ArrayList
import java.util.HashMap
import java.util.stream.Collectors
import java.util.stream.Stream

class UnpackedSegment(private val path: Stream<BetterBlockPos>, private val finished: Boolean) {
    fun append(other: Stream<BetterBlockPos>, otherFinished: Boolean): UnpackedSegment = UnpackedSegment(Stream.concat(path, other), otherFinished)
    fun prepend(other: Stream<BetterBlockPos>): UnpackedSegment = UnpackedSegment(Stream.concat(other, path), finished)
    fun collect(): MutableList<BetterBlockPos> {
        val path = path.collect(Collectors.toList())
        val out = ArrayList<BetterBlockPos>(path.size)
        val index = HashMap<BetterBlockPos, Int>()
        for (pos in path) {
            val j = index[pos]
            if (j == null) {
                index[pos] = out.size
                out.add(pos)
                continue
            }
            while (out.size > j + 1) index.remove(out.removeAt(out.size - 1))
        }
        return out
    }
    fun isFinished(): Boolean = finished
    companion object {
        @JvmStatic fun from(segment: PathSegment): UnpackedSegment = UnpackedSegment(segment.blocks.stream().map { BetterBlockPos(it) }, segment.finished)
    }
}
