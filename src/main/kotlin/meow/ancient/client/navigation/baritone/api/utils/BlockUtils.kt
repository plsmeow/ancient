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

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.level.block.Block

class BlockUtils private constructor() {
    companion object {
        @Volatile private var resourceCache: Map<String, Block?> = HashMap()

        @JvmStatic fun blockToString(block: Block): String {
            val location = BuiltInRegistries.BLOCK.getKey(block)
            var name = location.path
            if (location.namespace != "minecraft") name = location.toString()
            return name
        }

        @JvmStatic fun stringToBlockRequired(name: String): Block = stringToBlockNullable(name)
            ?: throw IllegalArgumentException(String.format("Invalid block name %s", name))

        @JvmStatic fun stringToBlockNullable(name: String): Block? {
            var block = resourceCache[name]
            if (block != null) return block
            if (resourceCache.containsKey(name)) return null
            block = BuiltInRegistries.BLOCK.getOptional(Identifier.tryParse(if (name.contains(":")) name else "minecraft:$name")).orElse(null)
            val copy = HashMap(resourceCache)
            copy[name] = block
            resourceCache = copy
            return block
        }
    }
}
