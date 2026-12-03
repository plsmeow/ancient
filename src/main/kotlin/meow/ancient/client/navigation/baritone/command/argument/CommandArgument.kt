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
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidTypeException
import meow.ancient.client.navigation.baritone.command.argparser.ArgParserManager

open class CommandArgument internal constructor(private val index: Int, private val value: String, private val rawRest: String) : ICommandArgument {
    override fun getIndex(): Int = index
    override fun getValue(): String = value
    override fun getRawRest(): String = rawRest
    override fun <E : Enum<*>> getEnum(enumClass: Class<E>): E = enumClass.enumConstants.firstOrNull { it.name.equals(value, true) }
        ?: throw CommandInvalidTypeException(this, enumClass.simpleName)
    override fun <T> getAs(type: Class<T>): T = ArgParserManager.INSTANCE.parseStateless(type, this)
    override fun <T> `is`(type: Class<T>): Boolean = try { getAs(type); true } catch (_: Throwable) { false }
    override fun <T, S> getAs(type: Class<T>, stateType: Class<S>, state: S): T = ArgParserManager.INSTANCE.parseStated(type, stateType, this, state)
    override fun <T, S> `is`(type: Class<T>, stateType: Class<S>, state: S): Boolean = try { getAs(type, stateType, state); true } catch (_: Throwable) { false }
}
