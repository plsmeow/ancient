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
import net.minecraft.world.phys.Vec3
import java.util.AbstractList
import java.util.Collections

class NetherPath(private val backing: List<BetterBlockPos>) : AbstractList<BetterBlockPos>() {
    override fun get(index: Int): BetterBlockPos = backing[index]
    override val size: Int get() = backing.size
    override fun getLast(): BetterBlockPos? = if (isEmpty()) null else backing[backing.size - 1]
    fun getVec(index: Int): Vec3 {
        val pos = get(index)
        return Vec3(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble())
    }
    companion object {
        private val EMPTY_PATH = NetherPath(Collections.emptyList())
        @JvmStatic fun emptyPath(): NetherPath = EMPTY_PATH
    }
}
