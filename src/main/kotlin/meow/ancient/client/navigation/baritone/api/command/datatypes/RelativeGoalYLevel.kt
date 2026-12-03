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
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalYLevel
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import net.minecraft.util.Mth
import java.util.stream.Stream

enum class RelativeGoalYLevel : IDatatypePost<GoalYLevel, BetterBlockPos> {
    INSTANCE;

    @Throws(CommandException::class)
    override fun apply(ctx: IDatatypeContext, original: BetterBlockPos?): GoalYLevel {
        val origin = original ?: BetterBlockPos.ORIGIN
        return GoalYLevel(Mth.floor(ctx.getConsumer().getDatatypePost(RelativeCoordinate.INSTANCE, origin.y.toDouble())!!))
    }

    override fun tabComplete(ctx: IDatatypeContext): Stream<String> {
        val consumer = ctx.getConsumer()
        if (consumer.hasAtMost(1)) return consumer.tabCompleteDatatype(RelativeCoordinate.INSTANCE)
        return Stream.empty()
    }
}
