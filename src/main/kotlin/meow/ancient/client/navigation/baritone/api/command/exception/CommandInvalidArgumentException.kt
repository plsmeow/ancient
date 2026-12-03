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

import meow.ancient.client.navigation.baritone.api.command.argument.ICommandArgument

abstract class CommandInvalidArgumentException : CommandErrorMessageException {
    @JvmField val arg: ICommandArgument

    protected constructor(arg: ICommandArgument, message: String?) : super(formatMessage(arg, message)) {
        this.arg = arg
    }

    protected constructor(arg: ICommandArgument, message: String?, cause: Throwable?) : super(formatMessage(arg, message), cause) {
        this.arg = arg
    }

    companion object {
        @JvmStatic
        private fun formatMessage(arg: ICommandArgument, message: String?): String = String.format(
            "Error at argument #%s: %s",
            if (arg.getIndex() == -1) "<unknown>" else Integer.toString(arg.getIndex() + 1),
            message
        )
    }
}
