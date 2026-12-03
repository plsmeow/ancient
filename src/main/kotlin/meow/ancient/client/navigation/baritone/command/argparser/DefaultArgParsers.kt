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
import meow.ancient.client.navigation.baritone.api.command.argument.ICommandArgument
import java.util.Arrays
import java.util.Locale

open class DefaultArgParsers {
    enum class IntArgumentParser : IArgParser.Stateless<Int> {
        INSTANCE;
        override fun getTarget(): Class<Int> = Int::class.javaObjectType
        override fun parseArg(arg: ICommandArgument): Int = Integer.parseInt(arg.getValue())
    }
    enum class LongArgumentParser : IArgParser.Stateless<Long> {
        INSTANCE;
        override fun getTarget(): Class<Long> = Long::class.javaObjectType
        override fun parseArg(arg: ICommandArgument): Long = java.lang.Long.parseLong(arg.getValue())
    }
    enum class FloatArgumentParser : IArgParser.Stateless<Float> {
        INSTANCE;
        override fun getTarget(): Class<Float> = Float::class.javaObjectType
        override fun parseArg(arg: ICommandArgument): Float {
            val value = arg.getValue()
            if (!value.matches("^([+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)|)$".toRegex())) throw IllegalArgumentException("failed float format check")
            return java.lang.Float.parseFloat(value)
        }
    }
    enum class DoubleArgumentParser : IArgParser.Stateless<Double> {
        INSTANCE;
        override fun getTarget(): Class<Double> = Double::class.javaObjectType
        override fun parseArg(arg: ICommandArgument): Double {
            val value = arg.getValue()
            if (!value.matches("^([+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)|)$".toRegex())) throw IllegalArgumentException("failed double format check")
            return java.lang.Double.parseDouble(value)
        }
    }
    open class BooleanArgumentParser : IArgParser.Stateless<Boolean> {
        override fun getTarget(): Class<Boolean> = Boolean::class.javaObjectType
        override fun parseArg(arg: ICommandArgument): Boolean {
            val value = arg.getValue()
            return if (TRUTHY_VALUES.contains(value.lowercase(Locale.US))) true
            else if (FALSY_VALUES.contains(value.lowercase(Locale.US))) false
            else throw IllegalArgumentException("invalid boolean")
        }
        companion object {
            @JvmField val INSTANCE = BooleanArgumentParser()
            @JvmField val TRUTHY_VALUES: List<String> = Arrays.asList("1", "true", "yes", "t", "y", "on", "enable")
            @JvmField val FALSY_VALUES: List<String> = Arrays.asList("0", "false", "no", "f", "n", "off", "disable")
        }
    }
    companion object {
        @JvmField val ALL: List<IArgParser<*>> = Arrays.asList(IntArgumentParser.INSTANCE, LongArgumentParser.INSTANCE, FloatArgumentParser.INSTANCE, DoubleArgumentParser.INSTANCE, BooleanArgumentParser.INSTANCE)
    }
}
