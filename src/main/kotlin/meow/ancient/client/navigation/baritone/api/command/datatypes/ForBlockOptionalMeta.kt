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

package meow.ancient.client.navigation.baritone.api.command.datatypes

import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMeta
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.level.block.state.properties.Property
import java.util.Arrays
import java.util.regex.Pattern
import java.util.stream.Collectors
import java.util.stream.Stream

enum class ForBlockOptionalMeta : IDatatypeFor<BlockOptionalMeta> {
    INSTANCE;

    @Throws(CommandException::class)
    override fun get(ctx: IDatatypeContext): BlockOptionalMeta = BlockOptionalMeta(ctx.getConsumer().getString())

    @Throws(CommandException::class)
    override fun tabComplete(ctx: IDatatypeContext): Stream<String> {
        val arg = ctx.getConsumer().peekString()
        if (!PATTERN.matcher(arg).matches()) {
            ctx.getConsumer().getString()
            return Stream.empty()
        }
        if (arg.endsWith("]")) {
            ctx.getConsumer().getString()
            return Stream.empty()
        }
        if (!arg.contains("[")) return ctx.getConsumer().tabCompleteDatatype(BlockById.INSTANCE)
        ctx.getConsumer().getString()
        val (blockId, properties) = splitLast(arg, '[')
        val block = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(blockId)).orElse(null) ?: return Stream.empty()
        val (leadingProperties, lastProperty) = splitLast(properties, ',')
        if (!lastProperty.contains("=")) {
            val usedProps = Arrays.stream(Pattern.compile(",").split(leadingProperties))
                .map { Pattern.compile("=").split(it)[0] }
                .collect(Collectors.toSet())
            val prefix = arg.substring(0, arg.length - lastProperty.length)
            return TabCompleteHelper()
                .append(block.getStateDefinition().getProperties().stream().map { it.getName() })
                .filter { !usedProps.contains(it) }
                .filterPrefix(lastProperty)
                .sortAlphabetically()
                .map { prefix + it }
                .stream()
        }
        val (lastName, lastValue) = splitLast(lastProperty, '=')
        val prefix = arg.substring(0, arg.length - lastValue.length)
        val property = block.getStateDefinition().getProperty(lastName) ?: return Stream.empty()
        return TabCompleteHelper()
            .append(getValues(property))
            .filterPrefix(lastValue)
            .sortAlphabetically()
            .map { prefix + it }
            .stream()
    }

    companion object {
        private var PATTERN: Pattern = Pattern.compile("(?:[a-z0-9_.-]+:)?(?:[a-z0-9/_.-]+(?:\\[(?:(?:[a-z0-9_.-]+=[a-z0-9_.-]+,)*(?:[a-z0-9_.-]+(?:=(?:[a-z0-9_.-]+(?:\\])?)?)?)?|\\])?)?)?")

        @JvmStatic
        private fun splitLast(string: String, chr: Char): Array<String> {
            val idx = string.lastIndexOf(chr)
            if (idx == -1) return arrayOf("", string)
            return arrayOf(string.substring(0, idx), string.substring(idx + 1))
        }

        @JvmStatic
        private fun <T : Comparable<T>> getValues(property: Property<T>): Stream<String> = property.getPossibleValues().stream().map { property.getName(it) }
    }
}
