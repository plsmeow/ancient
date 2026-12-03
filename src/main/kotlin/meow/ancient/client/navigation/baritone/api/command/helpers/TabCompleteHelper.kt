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

package meow.ancient.client.navigation.baritone.api.command.helpers

import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.command.manager.ICommandManager
import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil
import net.minecraft.resources.Identifier
import java.util.Arrays
import java.util.Comparator
import java.util.Locale
import java.util.function.Function
import java.util.function.Predicate
import java.util.stream.Stream

@JvmSuppressWildcards
open class TabCompleteHelper {
    private var stream: Stream<String>

    constructor(base: Array<String>) {
        stream = Arrays.stream(base)
    }

    constructor(base: List<String>) {
        stream = base.stream()
    }

    constructor() {
        stream = Stream.empty()
    }

    open fun append(source: Stream<String>): TabCompleteHelper {
        stream = Stream.concat(stream, source)
        return this
    }

    open fun append(vararg source: String): TabCompleteHelper = append(Arrays.stream(source))

    open fun append(num: Class<out Enum<*>>): TabCompleteHelper = append(
        Arrays.stream(num.enumConstants).map { it.name }.map { it.lowercase(Locale.getDefault()) }
    )

    open fun prepend(source: Stream<String>): TabCompleteHelper {
        stream = Stream.concat(source, stream)
        return this
    }

    open fun prepend(vararg source: String): TabCompleteHelper = prepend(Arrays.stream(source))

    open fun prepend(num: Class<out Enum<*>>): TabCompleteHelper = prepend(
        Arrays.stream(num.enumConstants).map { it.name }.map { it.lowercase(Locale.getDefault()) }
    )

    open fun map(transform: Function<String, String>): TabCompleteHelper {
        stream = stream.map(transform)
        return this
    }

    open fun filter(filter: Predicate<String>): TabCompleteHelper {
        stream = stream.filter(filter)
        return this
    }

    open fun sort(comparator: Comparator<String>): TabCompleteHelper {
        stream = stream.sorted(comparator)
        return this
    }

    open fun sortAlphabetically(): TabCompleteHelper = sort(String.CASE_INSENSITIVE_ORDER)

    open fun filterPrefix(prefix: String): TabCompleteHelper = filter {
        it.lowercase(Locale.US).startsWith(prefix.lowercase(Locale.US))
    }

    open fun filterPrefixNamespaced(prefix: String): TabCompleteHelper {
        val loc = Identifier.tryParse(prefix)
        if (loc == null) {
            stream = Stream.empty()
            return this
        }
        if (prefix.indexOf(':') >= 0) return filterPrefix(loc.toString())
        val search = prefix.lowercase(Locale.US)
        return filter { id ->
            val candidate = id.lowercase(Locale.US)
            val separator = candidate.indexOf(':')
            candidate.startsWith(search) || (separator >= 0 && candidate.substring(separator + 1).startsWith(search))
        }
    }

    open fun build(): Array<String> = stream.toArray { size -> arrayOfNulls<String>(size) }
    open fun stream(): Stream<String> = stream

    open fun addCommands(manager: ICommandManager): TabCompleteHelper = append(manager.getRegistry().descendingStream()
        .flatMap { it.getNames().stream() }
        .distinct())

    open fun addSettings(): TabCompleteHelper = append(BaritoneAPI.getSettings().allSettings.stream()
        .filter { !it.isJavaOnly() }
        .map { it.getName() }
        .sorted(String.CASE_INSENSITIVE_ORDER))

    open fun addModifiedSettings(): TabCompleteHelper = append(SettingsUtil.modifiedSettings(BaritoneAPI.getSettings()).stream()
        .map { it.getName() }
        .sorted(String.CASE_INSENSITIVE_ORDER))

    open fun addToggleableSettings(): TabCompleteHelper = append(BaritoneAPI.getSettings().getAllValuesByType(Boolean::class.javaObjectType).stream()
        .map { it.getName() }
        .sorted(String.CASE_INSENSITIVE_ORDER))
}
