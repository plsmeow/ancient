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

package meow.ancient.client.navigation.baritone.behavior.look

class ForkableRandom private constructor(private val s: LongArray) {
    constructor() : this(System.nanoTime() xor System.currentTimeMillis())
    constructor(seedIn: Long) : this(kotlin.run {
        var seed = seedIn
        fun splitmix64(): Long {
            seed += -7046029254386353131L
            var z = seed
            z = (z xor (z ushr 30)) * -4658895280553007687L
            z = (z xor (z ushr 27)) * -7723592293110705685L
            return z xor (z ushr 31)
        }
        longArrayOf(splitmix64(), splitmix64(), splitmix64(), splitmix64())
    })
    fun nextDouble(): Double = (next() ushr 11).toDouble() * DOUBLE_UNIT
    fun next(): Long {
        val result = rotl(s[0] + s[3], 23) + s[0]
        val t = s[1] shl 17
        s[2] = s[2] xor s[0]
        s[3] = s[3] xor s[1]
        s[1] = s[1] xor s[2]
        s[0] = s[0] xor s[3]
        s[2] = s[2] xor t
        s[3] = rotl(s[3], 45)
        return result
    }
    fun fork(): ForkableRandom = ForkableRandom(s.copyOf(4))
    companion object {
        private const val DOUBLE_UNIT = 1.1102230246251565E-16
        private fun rotl(x: Long, k: Int): Long = (x shl k) or (x ushr (64 - k))
    }
}
