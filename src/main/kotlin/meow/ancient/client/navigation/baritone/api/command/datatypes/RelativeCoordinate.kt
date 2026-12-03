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
import java.util.Locale
import java.util.regex.Pattern
import java.util.stream.Stream

enum class RelativeCoordinate : IDatatypePost<Double?, Double> {
    INSTANCE;

    @Throws(CommandException::class)
    override fun apply(ctx: IDatatypeContext, original: Double?): Double? {
        val origin = original ?: 0.0
        val matcher = PATTERN.matcher(ctx.getConsumer().getString())
        if (!matcher.matches()) throw IllegalArgumentException("pattern doesn't match")
        val isRelative = matcher.group(1).isNotEmpty()
        var offset = if (matcher.group(2).isEmpty()) 0.0 else java.lang.Double.parseDouble(
            Pattern.compile(ScalesAliasRegex).matcher(matcher.group(2)).replaceAll("")
        )
        if (matcher.group(2).lowercase(Locale.getDefault()).contains("k")) offset *= 1000
        if (matcher.group(2).lowercase(Locale.getDefault()).contains("m")) offset *= 1000000
        return if (isRelative) origin + offset else offset
    }

    @Throws(CommandException::class)
    override fun tabComplete(ctx: IDatatypeContext): Stream<String> {
        val consumer = ctx.getConsumer()
        if (!consumer.has(2) && Pattern.matches("^(~|$)", consumer.getString())) return Stream.of("~")
        return Stream.empty()
    }

    companion object {
        private var ScalesAliasRegex: String = "[kKmM]"
        private var PATTERN: Pattern = Pattern.compile("^(~?)([+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(" + ScalesAliasRegex + "?)|)$")
    }
}
