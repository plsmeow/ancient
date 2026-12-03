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
import java.util.concurrent.Callable
import java.util.concurrent.ForkJoinPool

class ChunkGeneratorHell private constructor(private val lperlinNoise1: NoiseGeneratorOctaves, private val lperlinNoise2: NoiseGeneratorOctaves, private val perlinNoise1: NoiseGeneratorOctaves) {
    fun generateChunk(x: Int, z: Int, chunk: Chunk) { prepareHeights(x, z, chunk) }
    private fun getHeights(xOffset: Int, yOffset: Int, zOffset: Int): DoubleArray {
        val buffer = DoubleArray(X_SIZE * Y_SIZE * Z_SIZE)
        val arTask = ForkJoinPool.commonPool().submit(Callable {
            lperlinNoise1.generateNoiseOctaves(xOffset, yOffset, zOffset, X_SIZE, Y_SIZE, Z_SIZE, 684.412, 2053.236, 684.412)
        })
        val brTask = ForkJoinPool.commonPool().submit(Callable {
            lperlinNoise2.generateNoiseOctaves(xOffset, yOffset, zOffset, X_SIZE, Y_SIZE, Z_SIZE, 684.412, 2053.236, 684.412)
        })
        val pnr = perlinNoise1.generateNoiseOctaves(xOffset, yOffset, zOffset, X_SIZE, Y_SIZE, Z_SIZE, 8.555150000000001, 34.2206, 8.555150000000001)
        val ar = arTask.join()
        val br = brTask.join()
        var i = 0
        val adouble = DoubleArray(Y_SIZE)
        for (j in 0 until Y_SIZE) {
            adouble[j] = Math.cos(j.toDouble() * Math.PI * 6.0 / Y_SIZE.toDouble()) * 2.0
            var d2 = j.toDouble()
            if (j > Y_SIZE / 2) d2 = (Y_SIZE - 1 - j).toDouble()
            if (d2 < 4.0) {
                d2 = 4.0 - d2
                adouble[j] -= d2 * d2 * d2 * 10.0
            }
        }
        for (l in 0 until X_SIZE) for (i1 in 0 until Z_SIZE) for (k in 0 until Y_SIZE) {
            val d4 = adouble[k]
            val d5 = ar[i] / 512.0
            val d6 = br[i] / 512.0
            val d7 = (pnr[i] / 10.0 + 1.0) / 2.0
            var d8 = if (d7 < 0.0) d5 else if (d7 > 1.0) d6 else d5 + (d6 - d5) * d7
            d8 -= d4
            if (k > Y_SIZE - 4) {
                val d9 = ((k - (Y_SIZE - 4)).toFloat() / 3.0F).toDouble()
                d8 = d8 * (1.0 - d9) + -10.0 * d9
            }
            buffer[i] = d8
            ++i
        }
        return buffer
    }
    private fun prepareHeights(x: Int, z: Int, primer: Chunk) {
        val buffer = getHeights(x * 4, 0, z * 4)
        val j = 64 / 2 + 1
        for (j1 in 0 until 4) for (k1 in 0 until 4) for (l1 in 0 until 16) {
            var d1 = buffer[((j1 + 0) * 5 + k1 + 0) * 17 + l1 + 0]
            var d2 = buffer[((j1 + 0) * 5 + k1 + 1) * 17 + l1 + 0]
            var d3 = buffer[((j1 + 1) * 5 + k1 + 0) * 17 + l1 + 0]
            var d4 = buffer[((j1 + 1) * 5 + k1 + 1) * 17 + l1 + 0]
            val d5 = (buffer[((j1 + 0) * 5 + k1 + 0) * 17 + l1 + 1] - d1) * 0.125
            val d6 = (buffer[((j1 + 0) * 5 + k1 + 1) * 17 + l1 + 1] - d2) * 0.125
            val d7 = (buffer[((j1 + 1) * 5 + k1 + 0) * 17 + l1 + 1] - d3) * 0.125
            val d8 = (buffer[((j1 + 1) * 5 + k1 + 1) * 17 + l1 + 1] - d4) * 0.125
            for (i2 in 0 until 8) {
                var d10 = d1
                var d11 = d2
                val d12 = (d3 - d1) * 0.25
                val d13 = (d4 - d2) * 0.25
                for (j2 in 0 until 4) {
                    var d15 = d10
                    val d16 = (d11 - d10) * 0.25
                    for (k2 in 0 until 4) {
                        var solid = false
                        if (l1 * 8 + i2 < j) solid = true
                        if (d15 > 0.0) solid = true
                        if (solid) primer.setBlock(j2 + j1 * 4, i2 + l1 * 8, k2 + k1 * 4, true)
                        d15 += d16
                    }
                    d10 += d12
                    d11 += d13
                }
                d1 += d5
                d2 += d6
                d3 += d7
                d4 += d8
            }
        }
    }
    companion object {
        private const val X_SIZE = 5
        private const val Y_SIZE = 17
        private const val Z_SIZE = 5
        @JvmStatic fun fromSeed(seed: Long): ChunkGeneratorHell {
            val rand = Random(seed)
            val a = NoiseGeneratorOctaves(rand, 16)
            val b = NoiseGeneratorOctaves(rand, 16)
            val c = NoiseGeneratorOctaves(rand, 8)
            return ChunkGeneratorHell(a, b, c)
        }
    }
}
