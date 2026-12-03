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

package meow.ancient.client.navigation.baritone.api.utils

import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.util.Mth

/**
 * A better BlockPos that has fewer hash collisions (and slightly more performant offsets)
 * <p>
 * Is it really faster to subclass BlockPos and calculate a hash in the constructor like this, taking everything into account?
 * Yes. 20% faster actually. It's called BETTER BlockPos for a reason. Source:
 * <a href="https://docs.google.com/spreadsheets/d/1GWjOjOZINkg_0MkRgKRPH1kUzxjsnEROD9u3UFh_DJc">Benchmark Spreadsheet</a>
 *
 * @author leijurv
 */
class BetterBlockPos : BlockPos {
    @JvmField val x: Int
    @JvmField val y: Int
    @JvmField val z: Int

    constructor(x: Int, y: Int, z: Int) : super(x, y, z) {
        this.x = x
        this.y = y
        this.z = z
    }

    constructor(x: Double, y: Double, z: Double) : this(Mth.floor(x), Mth.floor(y), Mth.floor(z))
    constructor(pos: BlockPos) : this(pos.x, pos.y, pos.z)

    override fun equals(other: Any?): Boolean {
        if (other == null) return false
        if (other is BetterBlockPos) return other.x == x && other.y == y && other.z == z
        val pos = other as BlockPos
        return pos.x == x && pos.y == y && pos.z == z
    }

    override fun above(): BetterBlockPos = BetterBlockPos(x, y + 1, z)
    override fun above(amount: Int): BetterBlockPos = if (amount == 0) this else BetterBlockPos(x, y + amount, z)
    override fun below(): BetterBlockPos = BetterBlockPos(x, y - 1, z)
    override fun below(amount: Int): BetterBlockPos = if (amount == 0) this else BetterBlockPos(x, y - amount, z)
    override fun relative(direction: Direction): BetterBlockPos {
        val vector = direction.unitVec3i
        return BetterBlockPos(x + vector.x, y + vector.y, z + vector.z)
    }
    override fun relative(direction: Direction, distance: Int): BetterBlockPos {
        if (distance == 0) return this
        val vector = direction.unitVec3i
        return BetterBlockPos(x + vector.x * distance, y + vector.y * distance, z + vector.z * distance)
    }
    override fun north(): BetterBlockPos = BetterBlockPos(x, y, z - 1)
    override fun north(amount: Int): BetterBlockPos = if (amount == 0) this else BetterBlockPos(x, y, z - amount)
    override fun south(): BetterBlockPos = BetterBlockPos(x, y, z + 1)
    override fun south(amount: Int): BetterBlockPos = if (amount == 0) this else BetterBlockPos(x, y, z + amount)
    override fun east(): BetterBlockPos = BetterBlockPos(x + 1, y, z)
    override fun east(amount: Int): BetterBlockPos = if (amount == 0) this else BetterBlockPos(x + amount, y, z)
    override fun west(): BetterBlockPos = BetterBlockPos(x - 1, y, z)
    override fun west(amount: Int): BetterBlockPos = if (amount == 0) this else BetterBlockPos(x - amount, y, z)

    fun distanceSq(to: BetterBlockPos): Double {
        val dx = x.toDouble() - to.x
        val dy = y.toDouble() - to.y
        val dz = z.toDouble() - to.z
        return dx * dx + dy * dy + dz * dz
    }

    fun distanceTo(to: BetterBlockPos): Double {
        val dx = x.toDouble() - to.x
        val dy = y.toDouble() - to.y
        val dz = z.toDouble() - to.z
        return Math.sqrt(dx * dx + dy * dy + dz * dz)
    }

    override fun toString(): String = String.format(
        "BetterBlockPos{x=%s,y=%s,z=%s}",
        SettingsUtil.maybeCensor(x),
        SettingsUtil.maybeCensor(y),
        SettingsUtil.maybeCensor(z)
    )

    companion object {
        private const val NUM_X_BITS = 26
        private const val NUM_Z_BITS = NUM_X_BITS
        private const val NUM_Y_BITS = 64 - NUM_X_BITS - NUM_Z_BITS
        private const val Y_SHIFT = NUM_Z_BITS
        private const val X_SHIFT = Y_SHIFT + NUM_Y_BITS
        private const val X_MASK = (1L shl NUM_X_BITS) - 1L
        private const val Y_MASK = (1L shl NUM_Y_BITS) - 1L
        private const val Z_MASK = (1L shl NUM_Z_BITS) - 1L

        @JvmField val ORIGIN = BetterBlockPos(0, 0, 0)

        @JvmStatic fun from(pos: BlockPos?): BetterBlockPos? = pos?.let(::BetterBlockPos)
        @JvmStatic fun longHash(pos: BetterBlockPos): Long = longHash(pos.x, pos.y, pos.z)
        @JvmStatic fun longHash(x: Int, y: Int, z: Int): Long {
            var hash = 3241L
            hash = 3457689L * hash + x
            hash = 8734625L * hash + y
            hash = 2873465L * hash + z
            return hash
        }
        @JvmStatic fun serializeToLong(x: Int, y: Int, z: Int): Long =
            ((x.toLong() and X_MASK) shl X_SHIFT) or ((y.toLong() and Y_MASK) shl Y_SHIFT) or (z.toLong() and Z_MASK)
        @JvmStatic fun deserializeFromLong(serialized: Long): BetterBlockPos {
            val x = (serialized shl (64 - X_SHIFT - NUM_X_BITS) shr (64 - NUM_X_BITS)).toInt()
            val y = (serialized shl (64 - Y_SHIFT - NUM_Y_BITS) shr (64 - NUM_Y_BITS)).toInt()
            val z = (serialized shl (64 - NUM_Z_BITS) shr (64 - NUM_Z_BITS)).toInt()
            return BetterBlockPos(x, y, z)
        }
    }
}
