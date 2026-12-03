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

package meow.ancient.client.navigation.baritone.command.defaults

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import java.util.Collections
import java.util.stream.Stream

open class CommandAlias : Command {
    private val shortDesc: String
    @JvmField val target: String

    constructor(baritone: IBaritone, names: kotlin.collections.List<String>, shortDesc: String, target: String) : super(baritone, *names.toTypedArray()) {
        this.shortDesc = shortDesc
        this.target = target
    }
    constructor(baritone: IBaritone, name: String, shortDesc: String, target: String) : super(baritone, name) {
        this.shortDesc = shortDesc
        this.target = target
    }

    override fun execute(label: String, args: IArgConsumer) {
        this.baritone.getCommandManager().execute(String.format("%s %s", target, args.rawRest()))
    }
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = this.baritone.getCommandManager().tabComplete(String.format("%s %s", target, args.rawRest()))
    override fun getShortDesc() = shortDesc
    override fun getLongDesc(): kotlin.collections.List<String> = listOf(String.format("This command is an alias, for: %s ...", target))
}
