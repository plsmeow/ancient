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

package meow.ancient.client.navigation.baritone.api.command.datatypes

import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.EntityType
import java.util.stream.Stream

enum class EntityClassById : IDatatypeFor<EntityType<*>> {
    INSTANCE;

    @Throws(CommandException::class)
    override fun get(ctx: IDatatypeContext): EntityType<*> {
        val id = Identifier.parse(ctx.getConsumer().getString())
        return BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null)
            ?: throw IllegalArgumentException("no entity found by that id")
    }

    @Throws(CommandException::class)
    override fun tabComplete(ctx: IDatatypeContext): Stream<String> = TabCompleteHelper()
        .append(BuiltInRegistries.ENTITY_TYPE.stream().map { it.toString() })
        .filterPrefixNamespaced(ctx.getConsumer().getString())
        .sortAlphabetically()
        .stream()
}
