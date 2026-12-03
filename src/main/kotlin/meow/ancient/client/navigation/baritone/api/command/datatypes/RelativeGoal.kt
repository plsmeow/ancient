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
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import java.util.stream.Stream

enum class RelativeGoal : IDatatypePost<Goal, BetterBlockPos> {
    INSTANCE;

    @Throws(CommandException::class)
    override fun apply(ctx: IDatatypeContext, original: BetterBlockPos?): Goal {
        val origin = original ?: BetterBlockPos.ORIGIN
        val consumer = ctx.getConsumer()
        val goalBlock = consumer.peekDatatypePostOrNull(RelativeGoalBlock.INSTANCE, origin)
        if (goalBlock != null) return goalBlock
        val goalXZ = consumer.peekDatatypePostOrNull(RelativeGoalXZ.INSTANCE, origin)
        if (goalXZ != null) return goalXZ
        val goalYLevel = consumer.peekDatatypePostOrNull(RelativeGoalYLevel.INSTANCE, origin)
        if (goalYLevel != null) return goalYLevel
        return GoalBlock(origin)
    }

    override fun tabComplete(ctx: IDatatypeContext): Stream<String> = ctx.getConsumer().tabCompleteDatatype(RelativeCoordinate.INSTANCE)
}
