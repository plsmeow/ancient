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

import java.util.Random

class NoiseGeneratorOctaves(random: Random, octaves: Int) {
    private val generators = Array(octaves) { NoiseGeneratorImproved(random) }
    fun generateNoiseOctaves(xOffset: Int, yOffset: Int, zOffset: Int, xSize: Int, ySize: Int, zSize: Int, xScale: Double, yScale: Double, zScale: Double): DoubleArray {
        val noiseArray = DoubleArray(xSize * ySize * zSize)
        var d3 = 1.0
        for (j in generators.indices) {
            var d0 = xOffset.toDouble() * d3 * xScale
            val d1 = yOffset.toDouble() * d3 * yScale
            var d2 = zOffset.toDouble() * d3 * zScale
            var k = lfloor(d0)
            var l = lfloor(d2)
            d0 -= k.toDouble()
            d2 -= l.toDouble()
            k %= 16777216L
            l %= 16777216L
            d0 += k.toDouble()
            d2 += l.toDouble()
            generators[j].populateNoiseArray(noiseArray, d0, d1, d2, xSize, ySize, zSize, xScale * d3, yScale * d3, zScale * d3, d3)
            d3 /= 2.0
        }
        return noiseArray
    }
    companion object {
        @JvmStatic private fun lfloor(value: Double): Long {
            val i = value.toLong()
            return if (value < i.toDouble()) i - 1L else i
        }
    }
}
