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

package meow.ancient.client.navigation.baritone.api.command.argparser

import meow.ancient.client.navigation.baritone.api.command.argument.ICommandArgument
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidTypeException
import meow.ancient.client.navigation.baritone.api.command.registry.Registry

interface IArgParserManager {
    fun <T> getParserStateless(type: Class<T>): IArgParser.Stateless<T>?
    fun <T, S> getParserStated(type: Class<T>, stateKlass: Class<S>): IArgParser.Stated<T, S>?
    @Throws(CommandInvalidTypeException::class)
    fun <T> parseStateless(type: Class<T>, arg: ICommandArgument): T
    @Throws(CommandInvalidTypeException::class)
    fun <T, S> parseStated(type: Class<T>, stateKlass: Class<S>, arg: ICommandArgument, state: S): T
    fun getRegistry(): Registry<IArgParser<*>>
}
