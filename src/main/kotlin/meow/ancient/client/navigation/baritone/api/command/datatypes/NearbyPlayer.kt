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
import net.minecraft.world.entity.player.Player
import java.util.stream.Stream

enum class NearbyPlayer : IDatatypeFor<Player?> {
    INSTANCE;

    @Throws(CommandException::class)
    override fun get(ctx: IDatatypeContext): Player? {
        val username = ctx.getConsumer().getString()
        return getPlayers(ctx).stream()
            .filter { it.getName().getString().equals(username, ignoreCase = true) }
            .findFirst().orElse(null)
    }

    @Throws(CommandException::class)
    override fun tabComplete(ctx: IDatatypeContext): Stream<String> = TabCompleteHelper()
        .append(getPlayers(ctx).stream().map { it.getName() }.map { it.getString() })
        .filterPrefix(ctx.getConsumer().getString())
        .sortAlphabetically()
        .stream()

    companion object {
        @JvmStatic
        private fun getPlayers(ctx: IDatatypeContext): List<Player> = ctx.getBaritone().getPlayerContext().world()!!.players()
    }
}
