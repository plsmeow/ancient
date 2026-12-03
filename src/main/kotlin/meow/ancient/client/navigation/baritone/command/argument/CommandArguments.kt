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

package meow.ancient.client.navigation.baritone.command.argument

import meow.ancient.client.navigation.baritone.api.command.argument.ICommandArgument
import java.util.ArrayList
import java.util.regex.Pattern

class CommandArguments private constructor() {
    companion object {
        private val ARG_PATTERN = Pattern.compile("\\S+")
        @JvmStatic fun from(string: String, preserveEmptyLast: Boolean): List<ICommandArgument> {
            val args = ArrayList<ICommandArgument>()
            val matcher = ARG_PATTERN.matcher(string)
            var lastEnd = -1
            while (matcher.find()) {
                args.add(CommandArgument(args.size, matcher.group(), string.substring(matcher.start())))
                lastEnd = matcher.end()
            }
            if (preserveEmptyLast && lastEnd < string.length) args.add(CommandArgument(args.size, "", ""))
            return args
        }
        @JvmStatic fun from(string: String): List<ICommandArgument> = from(string, false)
        @JvmStatic fun unknown(): CommandArgument = CommandArgument(-1, "<unknown>", "")
    }
}
