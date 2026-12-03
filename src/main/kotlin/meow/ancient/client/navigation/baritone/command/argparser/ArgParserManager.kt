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

package meow.ancient.client.navigation.baritone.command.argparser

import meow.ancient.client.navigation.baritone.api.command.argparser.IArgParser
import meow.ancient.client.navigation.baritone.api.command.argparser.IArgParserManager
import meow.ancient.client.navigation.baritone.api.command.argument.ICommandArgument
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidTypeException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandNoParserForTypeException
import meow.ancient.client.navigation.baritone.api.command.registry.Registry

@Suppress("UNCHECKED_CAST")
enum class ArgParserManager : IArgParserManager {
    INSTANCE;
    @JvmField val registry = Registry<IArgParser<*>>()
    init { DefaultArgParsers.ALL.forEach { registry.register(it) } }
    override fun <T> getParserStateless(type: Class<T>): IArgParser.Stateless<T>? = registry.descendingStream()
        .filter { it is IArgParser.Stateless<*> }.map { it as IArgParser.Stateless<*> }
        .filter { it.getTarget().isAssignableFrom(type) }.findFirst().orElse(null) as IArgParser.Stateless<T>?
    override fun <T, S> getParserStated(type: Class<T>, stateKlass: Class<S>): IArgParser.Stated<T, S>? = registry.descendingStream()
        .filter { it is IArgParser.Stated<*, *> }.map { it as IArgParser.Stated<*, *> }
        .filter { it.getTarget().isAssignableFrom(type) }.filter { it.getStateType().isAssignableFrom(stateKlass) }
        .findFirst().orElse(null) as IArgParser.Stated<T, S>?
    override fun <T> parseStateless(type: Class<T>, arg: ICommandArgument): T {
        val parser = getParserStateless(type) ?: throw CommandNoParserForTypeException(type)
        return try { parser.parseArg(arg) } catch (_: Exception) { throw CommandInvalidTypeException(arg, type.simpleName) }
    }
    override fun <T, S> parseStated(type: Class<T>, stateKlass: Class<S>, arg: ICommandArgument, state: S): T {
        val parser = getParserStated(type, stateKlass) ?: throw CommandNoParserForTypeException(type)
        return try { parser.parseArg(arg, state) } catch (_: Exception) { throw CommandInvalidTypeException(arg, type.simpleName) }
    }
    override fun getRegistry(): Registry<IArgParser<*>> = registry
}
