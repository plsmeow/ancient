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

class NoiseGeneratorImproved(random: Random) {
    private val permutations = ShortArray(512)
    private val xCoord: Double = random.nextDouble() * 256.0
    private val yCoord: Double = random.nextDouble() * 256.0
    private val zCoord: Double = random.nextDouble() * 256.0
    init {
        for (i in 0 until 256) permutations[i] = i.toShort()
        for (l in 0 until 256) {
            val j = random.nextInt(256 - l) + l
            val k = permutations[l]
            permutations[l] = permutations[j]
            permutations[j] = k
            permutations[l + 256] = permutations[l]
        }
    }
    fun populateNoiseArray(noiseArray: DoubleArray, xOffset: Double, yOffset: Double, zOffset: Double, xSize: Int, ySize: Int, zSize: Int, xScale: Double, yScale: Double, zScale: Double, noiseScale: Double) {
        if (ySize == 1) throw IllegalArgumentException("ySize == 1 uses a code path the native library did not keep")
        val p = permutations
        var i = 0
        val d0 = 1.0 / noiseScale
        var k = -1
        var d1 = 0.0
        var d2 = 0.0
        var d3 = 0.0
        var d4 = 0.0
        for (l2 in 0 until xSize) {
            var d5 = xOffset + l2.toDouble() * xScale + xCoord
            var i3 = d5.toInt()
            if (d5 < i3.toDouble()) --i3
            val j3 = i3 and 255
            d5 -= i3.toDouble()
            val d6 = d5 * d5 * d5 * (d5 * (d5 * 6.0 - 15.0) + 10.0)
            for (k3 in 0 until zSize) {
                var d7 = zOffset + k3.toDouble() * zScale + zCoord
                var l3 = d7.toInt()
                if (d7 < l3.toDouble()) --l3
                val i4 = l3 and 255
                d7 -= l3.toDouble()
                val d8 = d7 * d7 * d7 * (d7 * (d7 * 6.0 - 15.0) + 10.0)
                for (j4 in 0 until ySize) {
                    var d9 = yOffset + j4.toDouble() * yScale + yCoord
                    var k4 = d9.toInt()
                    if (d9 < k4.toDouble()) --k4
                    val l4 = k4 and 255
                    d9 -= k4.toDouble()
                    val d10 = d9 * d9 * d9 * (d9 * (d9 * 6.0 - 15.0) + 10.0)
                    if (j4 == 0 || l4 != k) {
                        k = l4
                        val l = p[j3] + l4
                        val i1 = p[l] + i4
                        val j1 = p[l + 1] + i4
                        val k1 = p[j3 + 1] + l4
                        val l1 = p[k1] + i4
                        val i2 = p[k1 + 1] + i4
                        d1 = lerp(d6, grad(p[i1].toInt(), d5, d9, d7), grad(p[l1].toInt(), d5 - 1.0, d9, d7))
                        d2 = lerp(d6, grad(p[j1].toInt(), d5, d9 - 1.0, d7), grad(p[i2].toInt(), d5 - 1.0, d9 - 1.0, d7))
                        d3 = lerp(d6, grad(p[i1 + 1].toInt(), d5, d9, d7 - 1.0), grad(p[l1 + 1].toInt(), d5 - 1.0, d9, d7 - 1.0))
                        d4 = lerp(d6, grad(p[j1 + 1].toInt(), d5, d9 - 1.0, d7 - 1.0), grad(p[i2 + 1].toInt(), d5 - 1.0, d9 - 1.0, d7 - 1.0))
                    }
                    val d11 = lerp(d10, d1, d2)
                    val d12 = lerp(d10, d3, d4)
                    val d13 = lerp(d8, d11, d12)
                    noiseArray[i++] += d13 * d0
                }
            }
        }
    }
    companion object {
        private val GRAD_X = doubleArrayOf(1.0, -1.0, 1.0, -1.0, 1.0, -1.0, 1.0, -1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, -1.0, 0.0)
        private val GRAD_Y = doubleArrayOf(1.0, 1.0, -1.0, -1.0, 0.0, 0.0, 0.0, 0.0, 1.0, -1.0, 1.0, -1.0, 1.0, -1.0, 1.0, -1.0)
        private val GRAD_Z = doubleArrayOf(0.0, 0.0, 0.0, 0.0, 1.0, 1.0, -1.0, -1.0, 1.0, 1.0, -1.0, -1.0, 0.0, 1.0, 0.0, -1.0)
        @JvmStatic private fun lerp(a: Double, b: Double, c: Double): Double = b + a * (c - b)
        @JvmStatic private fun grad(hash: Int, x: Double, y: Double, z: Double): Double {
            val i = hash and 15
            return GRAD_X[i] * x + GRAD_Y[i] * y + GRAD_Z[i] * z
        }
    }
}
