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

import java.util.Arrays

class Chunk private constructor(@JvmField val height: Int, private val shared: Boolean) {
    init { require(height > 0) { "Chunk height must be positive" } }

    @JvmField val sectionCount = (height - 1) / 16 + 1
    private val sections = arrayOfNulls<LongArray>(sectionCount)
    private val filled = ByteArray(sectionCount)

    constructor(height: Int) : this(height, false)

    fun section(y: Int): LongArray? = if (y >= 0 && y < height) sections[y shr 4] else null
    fun filled(y: Int): Int = if (y >= 0 && y < height) filled[y shr 4].toInt() and 0xFF else 0
    fun isSolid(x: Int, y: Int, z: Int): Boolean {
        val s = section(y) ?: return false
        val off = x2Offset(x, y, z)
        return ((s[off ushr 3] ushr (((off and 7) shl 3) + bitIndex(x, y, z))) and 1L) != 0L
    }
    fun setBlock(x: Int, y: Int, z: Int, solid: Boolean) {
        if (y < 0 || y >= height) return
        if (shared) throw UnsupportedOperationException("the shared air and solid chunks are read only")
        var s = sections[y shr 4]
        if (s == null) {
            if (!solid) return
            s = LongArray(SECTION_LONGS)
            sections[y shr 4] = s
        }
        val off = x2Offset(x, y, z)
        val mask = 1L shl (((off and 7) shl 3) + bitIndex(x, y, z))
        val x8 = x8Index(x, y, z)
        if (solid) {
            filled[y shr 4] = (filled[y shr 4].toInt() or (1 shl x8)).toByte()
            s[off ushr 3] = s[off ushr 3] or mask
        } else {
            s[off ushr 3] = s[off ushr 3] and mask.inv()
            if (allZero(s, x8 * (X8_BYTES / 8), X8_BYTES / 8)) {
                filled[y shr 4] = (filled[y shr 4].toInt() and (1 shl x8).inv()).toByte()
            }
        }
    }
    fun fillSection(section: Int, solid: Boolean) {
        if (section < 0 || section >= sectionCount) return
        if (shared) throw UnsupportedOperationException("the shared air and solid chunks are read only")
        if (!solid) {
            filled[section] = 0
            sections[section] = null
            return
        }
        var s = sections[section]
        if (s == null) {
            s = LongArray(SECTION_LONGS)
            sections[section] = s
        }
        val rows = minOf(16, height - (section shl 4))
        fillSolid(s, rows)
        filled[section] = solidOctants(rows)
    }
    fun isEmpty(size: Size, x: Int, y: Int, z: Int): Boolean = when (size) {
        Size.X1 -> !isSolid(x, y, z)
        Size.X2 -> isEmptyX2(x, y, z)
        Size.X4 -> isEmptyX4(x, y, z)
        Size.X8 -> isEmptyX8(x, y, z)
        else -> isEmptyX16(y)
    }
    fun isEmptyX16(y: Int): Boolean = filled(y) == 0
    fun isEmptyX8(x: Int, y: Int, z: Int): Boolean = (filled(y) and (1 shl x8Index(x, y, z))) == 0
    fun isEmptyX4(x: Int, y: Int, z: Int): Boolean {
        val s = section(y)
        return s == null || s[x8Index(x, y, z) * (X8_BYTES / 8) + x4Index(x, y, z)] == 0L
    }
    fun isEmptyX2(x: Int, y: Int, z: Int): Boolean {
        val s = section(y)
        return s == null || byteAt(s, x2Offset(x, y, z)) == 0
    }
    fun toBytes(): ByteArray {
        val out = ByteArray(sectionCount * SECTION_LONGS * 8)
        for (i in 0 until sectionCount) {
            val s = sections[i] ?: continue
            for (j in 0 until SECTION_LONGS) {
                val v = s[j]
                for (k in 0 until 8) out[(i * SECTION_LONGS + j) * 8 + k] = (v ushr (k * 8)).toByte()
            }
        }
        return out
    }
    companion object {
        const val SECTION_LONGS = 64
        const val X8_BYTES = 64
        const val X4_BYTES = 8
        @JvmStatic fun air(height: Int): Chunk = Chunk(height, true)
        @JvmStatic fun solid(height: Int): Chunk = Chunk(height, true).apply {
            val full = LongArray(SECTION_LONGS) { -1L }
            for (i in 0 until sectionCount) {
                val rows = minOf(16, height - (i shl 4))
                sections[i] = if (rows == 16) full else LongArray(SECTION_LONGS).also { fillSolid(it, rows) }
                filled[i] = solidOctants(rows)
            }
        }
        private fun solidOctants(rows: Int): Byte = if (rows > 8) 0xFF.toByte() else 0x33.toByte()
        private fun fillSolid(section: LongArray, rows: Int) {
            if (rows == 16) {
                Arrays.fill(section, -1L)
                return
            }
            Arrays.fill(section, 0L)
            for (y in 0 until rows) for (z in 0 until 16) for (x in 0 until 16) {
                val off = x2Offset(x, y, z)
                section[off ushr 3] = section[off ushr 3] or (1L shl (((off and 7) shl 3) + bitIndex(x, y, z)))
            }
        }
        @JvmStatic fun x8Index(x: Int, y: Int, z: Int): Int = ((x and 8) shr 1) or ((y and 8) shr 2) or ((z and 8) shr 3)
        @JvmStatic fun x4Index(x: Int, y: Int, z: Int): Int = (x and 4) or ((y and 4) shr 1) or ((z and 4) shr 2)
        @JvmStatic fun x2Index(x: Int, y: Int, z: Int): Int = ((x and 2) shl 1) or (y and 2) or ((z and 2) shr 1)
        @JvmStatic fun bitIndex(x: Int, y: Int, z: Int): Int = ((x and 1) shl 2) or ((y and 1) shl 1) or (z and 1)
        @JvmStatic fun x2Offset(x: Int, y: Int, z: Int): Int = x8Index(x, y, z) * X8_BYTES + x4Index(x, y, z) * X4_BYTES + x2Index(x, y, z)
        @JvmStatic fun byteAt(section: LongArray, off: Int): Int = (section[off ushr 3] ushr ((off and 7) shl 3)).toInt() and 0xFF
        @JvmStatic fun allZero(section: LongArray, from: Int, longs: Int): Boolean {
            var acc = 0L
            for (i in 0 until longs) acc = acc or section[from + i]
            return acc == 0L
        }
    }
}
