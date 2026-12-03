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

package meow.ancient.client.navigation.baritone.api.process

import net.minecraft.world.entity.Entity
import net.minecraft.world.item.ItemStack
import java.util.function.Predicate

interface IFollowProcess : IBaritoneProcess {
    fun follow(filter: Predicate<Entity>)
    fun pickup(filter: Predicate<ItemStack>)
    fun following(): List<Entity>?
    fun currentFilter(): Predicate<Entity>?
    fun cancel() = onLostControl()
}
