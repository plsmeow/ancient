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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone. If not, see <https://www.gnu.org/licenses/>.
 */

package meow.ancient.client.navigation.baritone.command.defaults

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandErrorMessageException
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import meow.ancient.client.navigation.baritone.api.command.datatypes.IDatatypeFor
import meow.ancient.client.navigation.baritone.api.command.datatypes.EntityClassById
import meow.ancient.client.navigation.baritone.api.command.datatypes.NearbyPlayer
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidStateException
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import java.util.Locale
import java.util.function.Predicate
import java.util.stream.Stream

open class FollowCommand(baritone: IBaritone) : Command(baritone, "follow") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMin(1)
        var group: FollowGroup? = null
        val entities = ArrayList<Entity>()
        val classes = ArrayList<EntityType<*>>()
        if (args.hasExactlyOne()) {
            group = args.getEnum(FollowGroup::class.java)
            baritone.getFollowProcess().follow(group!!.filter)
        } else {
            args.requireMin(2)
            val list = args.getEnum(FollowList::class.java)
            while (args.hasAny()) {
                val gotten: Any = args.getDatatypeFor(list.datatype as IDatatypeFor<Any>)
                when (gotten) { is EntityType<*> -> classes.add(gotten); is Entity -> entities.add(gotten) }
            }
            if (classes.isEmpty()) baritone.getFollowProcess().follow { entities.contains(it) }
            else baritone.getFollowProcess().follow { entity -> classes.any { entity.type == it } }
        }
        if (group != null) logDirect(String.format("Following all %s", group.name.lowercase(Locale.US)))
        else if (classes.isEmpty()) {
            if (entities.isEmpty()) throw NoEntitiesException()
            logDirect("Following these entities:"); entities.map(Entity::toString).forEach(this::logDirect)
        } else {
            logDirect("Following these types of entities:")
            classes.stream().map(BuiltInRegistries.ENTITY_TYPE::getKey).map { it!! }.map(Identifier::toString).forEach(this::logDirect)
        }
    }
    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> {
        if (args.hasExactlyOne()) return TabCompleteHelper().append(FollowGroup::class.java).append(FollowList::class.java).filterPrefix(args.getString()).stream()
        val datatype = try { args.getEnum(FollowList::class.java).datatype } catch (e: NullPointerException) { return Stream.empty() }
        while (args.has(2)) { if (args.peekDatatypeOrNull(datatype) == null) return Stream.empty(); args.get() }
        return args.tabCompleteDatatype(datatype)
    }
    override fun getShortDesc() = "Follow entity things"
    override fun getLongDesc(): List<String> = listOf("The follow command tells Baritone to follow certain kinds of entities.", "", "Usage:", "> follow entities - Follows all entities.", "> follow entity <entity1> <entity2> <...> - Follow certain entities (for example 'skeleton', 'horse' etc.)", "> follow players - Follow players", "> follow player <username1> <username2> <...> - Follow certain players")
    private enum class FollowGroup(val filter: Predicate<Entity>) { ENTITIES(Predicate { it is LivingEntity }), PLAYERS(Predicate { it is Player }) }
    private enum class FollowList(val datatype: IDatatypeFor<*>) { ENTITY(EntityClassById.INSTANCE), PLAYER(NearbyPlayer.INSTANCE) }
    class NoEntitiesException : CommandErrorMessageException("No valid entities in range!")
}
