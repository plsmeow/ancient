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

package meow.ancient.client.navigation.baritone.api.command.exception

import meow.ancient.client.navigation.baritone.api.command.ICommand
import meow.ancient.client.navigation.baritone.api.command.argument.ICommandArgument
import meow.ancient.client.navigation.baritone.api.utils.Helper.Companion.HELPER

@JvmSuppressWildcards
open class CommandUnhandledException : RuntimeException, ICommandException {
    constructor(message: String?) : super(message)
    constructor(cause: Throwable?) : super(cause)
    override fun handle(command: ICommand?, args: List<ICommandArgument>?) {
        HELPER.logUnhandledException(this)
    }
}
