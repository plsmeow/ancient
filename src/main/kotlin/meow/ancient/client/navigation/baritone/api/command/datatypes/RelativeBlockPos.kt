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
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import java.util.stream.Stream

enum class RelativeBlockPos : IDatatypePost<BetterBlockPos, BetterBlockPos> {
    INSTANCE;

    @Throws(CommandException::class)
    override fun apply(ctx: IDatatypeContext, original: BetterBlockPos?): BetterBlockPos {
        val origin = original ?: BetterBlockPos.ORIGIN
        val consumer = ctx.getConsumer()
        return BetterBlockPos(
            consumer.getDatatypePost(RelativeCoordinate.INSTANCE, origin.x.toDouble())!!,
            consumer.getDatatypePost(RelativeCoordinate.INSTANCE, origin.y.toDouble())!!,
            consumer.getDatatypePost(RelativeCoordinate.INSTANCE, origin.z.toDouble())!!
        )
    }

    @Throws(CommandException::class)
    override fun tabComplete(ctx: IDatatypeContext): Stream<String> {
        val consumer = ctx.getConsumer()
        if (consumer.hasAny() && !consumer.has(4)) {
            while (consumer.has(2)) {
                if (consumer.peekDatatypeOrNull(RelativeCoordinate.INSTANCE) == null) break
                consumer.get()
            }
            return consumer.tabCompleteDatatype(RelativeCoordinate.INSTANCE)
        }
        return Stream.empty()
    }
}
