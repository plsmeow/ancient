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

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.argument.ICommandArgument
import meow.ancient.client.navigation.baritone.api.command.datatypes.IDatatype
import meow.ancient.client.navigation.baritone.api.command.datatypes.IDatatypeContext
import meow.ancient.client.navigation.baritone.api.command.datatypes.IDatatypeFor
import meow.ancient.client.navigation.baritone.api.command.datatypes.IDatatypePost
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidTypeException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandNotEnoughArgumentsException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandTooManyArgumentsException
import meow.ancient.client.navigation.baritone.api.command.manager.ICommandManager
import java.util.ArrayList
import java.util.Deque
import java.util.LinkedList
import java.util.stream.Stream

@JvmSuppressWildcards
open class ArgConsumer private constructor(private val manager: ICommandManager, args: Deque<ICommandArgument>, consumed: Deque<ICommandArgument>) : IArgConsumer {
    private val context: IDatatypeContext = Context()
    private val args = LinkedList(args)
    private val consumed: Deque<ICommandArgument> = LinkedList(consumed)
    constructor(manager: ICommandManager, args: List<ICommandArgument>) : this(manager, LinkedList(args), LinkedList())
    override fun getArgs(): LinkedList<ICommandArgument> = args
    override fun getConsumed(): Deque<ICommandArgument> = consumed
    override fun has(num: Int): Boolean = args.size >= num
    override fun hasAny(): Boolean = has(1)
    override fun hasAtMost(num: Int): Boolean = args.size <= num
    override fun hasAtMostOne(): Boolean = hasAtMost(1)
    override fun hasExactly(num: Int): Boolean = args.size == num
    override fun hasExactlyOne(): Boolean = hasExactly(1)
    override fun peek(index: Int): ICommandArgument { requireMin(index + 1); return args[index] }
    override fun peek(): ICommandArgument = peek(0)
    override fun `is`(type: Class<*>, index: Int): Boolean = peek(index).`is`(type)
    override fun `is`(type: Class<*>): Boolean = `is`(type, 0)
    override fun peekString(index: Int): String = peek(index).getValue()
    override fun peekString(): String = peekString(0)
    override fun <E : Enum<*>> peekEnum(enumClass: Class<E>, index: Int): E = peek(index).getEnum(enumClass)
    override fun <E : Enum<*>> peekEnum(enumClass: Class<E>): E = peekEnum(enumClass, 0)
    override fun <E : Enum<*>> peekEnumOrNull(enumClass: Class<E>, index: Int): E? = try { peekEnum(enumClass, index) } catch (_: CommandInvalidTypeException) { null }
    override fun <E : Enum<*>> peekEnumOrNull(enumClass: Class<E>): E? = peekEnumOrNull(enumClass, 0)
    override fun <T> peekAs(type: Class<T>, index: Int): T = peek(index).getAs(type)
    override fun <T> peekAs(type: Class<T>): T = peekAs(type, 0)
    override fun <T> peekAsOrDefault(type: Class<T>, def: T?, index: Int): T? = try { peekAs(type, index) } catch (_: CommandInvalidTypeException) { def }
    override fun <T> peekAsOrDefault(type: Class<T>, def: T?): T? = peekAsOrDefault(type, def, 0)
    override fun <T> peekAsOrNull(type: Class<T>, index: Int): T? = peekAsOrDefault(type, null, index)
    override fun <T> peekAsOrNull(type: Class<T>): T? = peekAsOrNull(type, 0)
    override fun <T> peekDatatype(datatype: IDatatypeFor<T>): T = copy().getDatatypeFor(datatype)
    override fun <T, O> peekDatatype(datatype: IDatatypePost<T, O>): T = peekDatatype(datatype, null)
    override fun <T, O> peekDatatype(datatype: IDatatypePost<T, O>, original: O?): T = copy().getDatatypePost(datatype, original)
    override fun <T> peekDatatypeOrNull(datatype: IDatatypeFor<T>): T? = copy().getDatatypeForOrNull(datatype)
    override fun <T, O> peekDatatypeOrNull(datatype: IDatatypePost<T, O>): T? = copy().getDatatypePostOrNull(datatype, null)
    override fun <T, O, D : IDatatypePost<T, O>> peekDatatypePost(datatype: D, original: O?): T = copy().getDatatypePost(datatype, original)
    override fun <T, O, D : IDatatypePost<T, O>> peekDatatypePostOrDefault(datatype: D, original: O?, def: T?): T? = copy().getDatatypePostOrDefault(datatype, original, def)
    override fun <T, O, D : IDatatypePost<T, O>> peekDatatypePostOrNull(datatype: D, original: O?): T? = peekDatatypePostOrDefault(datatype, original, null)
    override fun <T, D : IDatatypeFor<T>> peekDatatypeFor(datatype: Class<D>): T = copy().peekDatatypeFor(datatype)
    override fun <T, D : IDatatypeFor<T>> peekDatatypeForOrDefault(datatype: Class<D>, def: T?): T? = copy().peekDatatypeForOrDefault(datatype, def)
    override fun <T, D : IDatatypeFor<T>> peekDatatypeForOrNull(datatype: Class<D>): T? = peekDatatypeForOrDefault(datatype, null)
    override fun get(): ICommandArgument { requireMin(1); val arg = args.removeFirst(); consumed.add(arg); return arg }
    override fun getString(): String = get().getValue()
    override fun <E : Enum<*>> getEnum(enumClass: Class<E>): E = get().getEnum(enumClass)
    override fun <E : Enum<*>> getEnumOrDefault(enumClass: Class<E>, def: E?): E? = try { peekEnum(enumClass); getEnum(enumClass) } catch (_: CommandInvalidTypeException) { def }
    override fun <E : Enum<*>> getEnumOrNull(enumClass: Class<E>): E? = getEnumOrDefault(enumClass, null)
    override fun <T> getAs(type: Class<T>): T = get().getAs(type)
    override fun <T> getAsOrDefault(type: Class<T>, def: T?): T? = try { val value = peek().getAs(type); get(); value } catch (_: CommandInvalidTypeException) { def }
    override fun <T> getAsOrNull(type: Class<T>): T? = getAsOrDefault(type, null)
    override fun <T, O, D : IDatatypePost<T, O>> getDatatypePost(datatype: D, original: O?): T {
        try { return datatype.apply(context, original) }
        catch (e: Exception) {
            if (Baritone.settings().verboseCommandExceptions.value) e.printStackTrace()
            throw CommandInvalidTypeException(if (hasAny()) peek() else consumed(), datatype.javaClass.simpleName, e)
        }
    }
    override fun <T, O, D : IDatatypePost<T, O>> getDatatypePostOrDefault(datatype: D, original: O?, _default: T?): T? {
        val argsSnapshot = ArrayList(args)
        val consumedSnapshot = ArrayList(consumed)
        return try { getDatatypePost(datatype, original) }
        catch (_: Exception) { args.clear(); args.addAll(argsSnapshot); consumed.clear(); consumed.addAll(consumedSnapshot); _default }
    }
    override fun <T, O, D : IDatatypePost<T, O>> getDatatypePostOrNull(datatype: D, original: O?): T? = getDatatypePostOrDefault(datatype, original, null)
    override fun <T, D : IDatatypeFor<T>> getDatatypeFor(datatype: D): T {
        try { return datatype.get(context) }
        catch (e: Exception) {
            if (Baritone.settings().verboseCommandExceptions.value) e.printStackTrace()
            throw CommandInvalidTypeException(if (hasAny()) peek() else consumed(), datatype.javaClass.simpleName, e)
        }
    }
    override fun <T, D : IDatatypeFor<T>> getDatatypeForOrDefault(datatype: D, def: T?): T? {
        val argsSnapshot = ArrayList(args)
        val consumedSnapshot = ArrayList(consumed)
        return try { getDatatypeFor(datatype) }
        catch (_: Exception) { args.clear(); args.addAll(argsSnapshot); consumed.clear(); consumed.addAll(consumedSnapshot); def }
    }
    override fun <T, D : IDatatypeFor<T>> getDatatypeForOrNull(datatype: D): T? = getDatatypeForOrDefault(datatype, null)
    override fun <T : IDatatype> tabCompleteDatatype(datatype: T): Stream<String> {
        try { return datatype.tabComplete(context) }
        catch (_: CommandException) { }
        catch (e: Exception) { e.printStackTrace() }
        return Stream.empty()
    }
    override fun rawRest(): String = if (args.size > 0) args.first.getRawRest() else ""
    override fun requireMin(min: Int) { if (args.size < min) throw CommandNotEnoughArgumentsException(min + consumed.size) }
    override fun requireMax(max: Int) { if (args.size > max) throw CommandTooManyArgumentsException(max + consumed.size) }
    override fun requireExactly(args: Int) { requireMin(args); requireMax(args) }
    override fun hasConsumed(): Boolean = !consumed.isEmpty()
    override fun consumed(): ICommandArgument = if (consumed.size > 0) consumed.last else CommandArguments.unknown()
    override fun consumedString(): String = consumed().getValue()
    override fun copy(): ArgConsumer = ArgConsumer(manager, args, consumed)
    private inner class Context : IDatatypeContext {
        override fun getBaritone(): IBaritone = manager.getBaritone()
        override fun getConsumer(): ArgConsumer = this@ArgConsumer
    }
}
