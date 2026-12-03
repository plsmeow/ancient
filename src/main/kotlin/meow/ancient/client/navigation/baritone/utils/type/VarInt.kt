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

package meow.ancient.client.navigation.baritone.utils.type

class VarInt(value: Int) {
    private val value: Int = value
    private val serialized: ByteArray = serialize0(this.value)
    private val size: Int = this.serialized.size

    fun getValue(): Int = this.value
    fun getSize(): Int = this.size
    fun serialize(): ByteArray = this.serialized

    companion object {
        private fun serialize0(valueIn: Int): ByteArray {
            val requiredBits = 32 - Integer.numberOfLeadingZeros(valueIn)
            val size = Math.max(1, (6 + requiredBits) / 7)
            val bytes = ByteArray(size)
            var i = 0
            var value = valueIn
            while ((value and 0xFFFFFF80.toInt()) != 0) {
                bytes[i++] = (value and 0x7F or 0x80).toByte()
                value = value ushr 7
            }
            bytes[i++] = value.toByte()
            return bytes
        }

        @JvmStatic
        fun read(bytes: ByteArray): VarInt = read(bytes, 0)

        @JvmStatic
        fun read(bytes: ByteArray, start: Int): VarInt {
            var value = 0
            var size = 0
            var index = start
            while (true) {
                val b = bytes[index++].toInt()
                value = value or ((b and 0x7F) shl (size++ * 7))
                if (size > 5) throw IllegalArgumentException("VarInt size cannot exceed 5 bytes")
                if ((b and 0x80) == 0) break
            }
            return VarInt(value)
        }
    }
}
