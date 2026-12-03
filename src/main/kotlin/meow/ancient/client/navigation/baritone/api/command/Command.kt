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

package meow.ancient.client.navigation.baritone.api.command

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import java.util.Collections
import java.util.Locale
import java.util.Arrays
import java.util.stream.Collectors

abstract class Command protected constructor(baritone: IBaritone, vararg names: String) : ICommand {
    @JvmField protected val names: List<String> = Collections.unmodifiableList(Arrays.stream(names)
        .map { it.lowercase(Locale.US) }.collect(Collectors.toList()))
    @JvmField protected var baritone: IBaritone = baritone
    @JvmField protected var ctx: IPlayerContext = baritone.getPlayerContext()

    final override fun getNames(): List<String> = names
}
