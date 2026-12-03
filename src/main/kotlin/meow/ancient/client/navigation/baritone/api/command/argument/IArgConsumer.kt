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

package meow.ancient.client.navigation.baritone.api.command.argument

import meow.ancient.client.navigation.baritone.api.command.datatypes.IDatatype
import meow.ancient.client.navigation.baritone.api.command.datatypes.IDatatypeFor
import meow.ancient.client.navigation.baritone.api.command.datatypes.IDatatypePost
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidTypeException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandNotEnoughArgumentsException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandTooManyArgumentsException
import java.util.Deque
import java.util.LinkedList
import java.util.stream.Stream

interface IArgConsumer {
    fun getArgs(): LinkedList<ICommandArgument>
    fun getConsumed(): Deque<ICommandArgument>
    fun has(num: Int): Boolean
    fun hasAny(): Boolean
    fun hasAtMost(num: Int): Boolean
    fun hasAtMostOne(): Boolean
    fun hasExactly(num: Int): Boolean
    fun hasExactlyOne(): Boolean
    @Throws(CommandNotEnoughArgumentsException::class)
    fun peek(index: Int): ICommandArgument
    @Throws(CommandNotEnoughArgumentsException::class)
    fun peek(): ICommandArgument
    @Throws(CommandNotEnoughArgumentsException::class)
    fun `is`(type: Class<*>, index: Int): Boolean
    @Throws(CommandNotEnoughArgumentsException::class)
    fun `is`(type: Class<*>): Boolean
    @Throws(CommandNotEnoughArgumentsException::class)
    fun peekString(index: Int): String
    @Throws(CommandNotEnoughArgumentsException::class)
    fun peekString(): String
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <E : Enum<*>> peekEnum(enumClass: Class<E>, index: Int): E
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <E : Enum<*>> peekEnum(enumClass: Class<E>): E
    @Throws(CommandNotEnoughArgumentsException::class)
    fun <E : Enum<*>> peekEnumOrNull(enumClass: Class<E>, index: Int): E?
    @Throws(CommandNotEnoughArgumentsException::class)
    fun <E : Enum<*>> peekEnumOrNull(enumClass: Class<E>): E?
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <T> peekAs(type: Class<T>, index: Int): T
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <T> peekAs(type: Class<T>): T
    @Throws(CommandNotEnoughArgumentsException::class)
    fun <T> peekAsOrDefault(type: Class<T>, def: T?, index: Int): T?
    @Throws(CommandNotEnoughArgumentsException::class)
    fun <T> peekAsOrDefault(type: Class<T>, def: T?): T?
    @Throws(CommandNotEnoughArgumentsException::class)
    fun <T> peekAsOrNull(type: Class<T>, index: Int): T?
    @Throws(CommandNotEnoughArgumentsException::class)
    fun <T> peekAsOrNull(type: Class<T>): T?
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <T> peekDatatype(datatype: IDatatypeFor<T>): T
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <T, O> peekDatatype(datatype: IDatatypePost<T, O>): T
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <T, O> peekDatatype(datatype: IDatatypePost<T, O>, original: O?): T
    fun <T> peekDatatypeOrNull(datatype: IDatatypeFor<T>): T?
    fun <T, O> peekDatatypeOrNull(datatype: IDatatypePost<T, O>): T?
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <T, O, D : IDatatypePost<T, O>> peekDatatypePost(datatype: D, original: O?): T
    fun <T, O, D : IDatatypePost<T, O>> peekDatatypePostOrDefault(datatype: D, original: O?, def: T?): T?
    fun <T, O, D : IDatatypePost<T, O>> peekDatatypePostOrNull(datatype: D, original: O?): T?
    fun <T, D : IDatatypeFor<T>> peekDatatypeFor(datatype: Class<D>): T
    fun <T, D : IDatatypeFor<T>> peekDatatypeForOrDefault(datatype: Class<D>, def: T?): T?
    fun <T, D : IDatatypeFor<T>> peekDatatypeForOrNull(datatype: Class<D>): T?
    @Throws(CommandNotEnoughArgumentsException::class)
    fun get(): ICommandArgument
    @Throws(CommandNotEnoughArgumentsException::class)
    fun getString(): String
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <E : Enum<*>> getEnum(enumClass: Class<E>): E
    @Throws(CommandNotEnoughArgumentsException::class)
    fun <E : Enum<*>> getEnumOrDefault(enumClass: Class<E>, def: E?): E?
    @Throws(CommandNotEnoughArgumentsException::class)
    fun <E : Enum<*>> getEnumOrNull(enumClass: Class<E>): E?
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <T> getAs(type: Class<T>): T
    @Throws(CommandNotEnoughArgumentsException::class)
    fun <T> getAsOrDefault(type: Class<T>, def: T?): T?
    @Throws(CommandNotEnoughArgumentsException::class)
    fun <T> getAsOrNull(type: Class<T>): T?
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <T, O, D : IDatatypePost<T, O>> getDatatypePost(datatype: D, original: O?): T
    fun <T, O, D : IDatatypePost<T, O>> getDatatypePostOrDefault(datatype: D, original: O?, _default: T?): T?
    fun <T, O, D : IDatatypePost<T, O>> getDatatypePostOrNull(datatype: D, original: O?): T?
    @Throws(CommandInvalidTypeException::class, CommandNotEnoughArgumentsException::class)
    fun <T, D : IDatatypeFor<T>> getDatatypeFor(datatype: D): T
    fun <T, D : IDatatypeFor<T>> getDatatypeForOrDefault(datatype: D, def: T?): T?
    fun <T, D : IDatatypeFor<T>> getDatatypeForOrNull(datatype: D): T?
    fun <T : IDatatype> tabCompleteDatatype(datatype: T): Stream<String>
    fun rawRest(): String
    @Throws(CommandNotEnoughArgumentsException::class)
    fun requireMin(min: Int)
    @Throws(CommandTooManyArgumentsException::class)
    fun requireMax(max: Int)
    @Throws(CommandException::class)
    fun requireExactly(args: Int)
    fun hasConsumed(): Boolean
    fun consumed(): ICommandArgument
    fun consumedString(): String
    fun copy(): IArgConsumer
}
