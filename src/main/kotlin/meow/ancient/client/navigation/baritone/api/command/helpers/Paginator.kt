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

package meow.ancient.client.navigation.baritone.api.command.helpers

import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidTypeException
import meow.ancient.client.navigation.baritone.api.utils.Helper
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import java.util.function.Function

@JvmSuppressWildcards
open class Paginator<E> : Helper {
    @JvmField val entries: List<E>
    @JvmField var pageSize: Int = 8
    @JvmField var page: Int = 1

    constructor(entries: List<E>) {
        this.entries = entries
    }

    constructor(vararg entries: E) {
        this.entries = entries.asList()
    }

    open fun setPageSize(pageSize: Int): Paginator<E> {
        this.pageSize = pageSize
        return this
    }

    open fun getMaxPage(): Int = (entries.size - 1) / pageSize + 1
    open fun validPage(page: Int): Boolean = page > 0 && page <= getMaxPage()

    open fun skipPages(pages: Int): Paginator<E> {
        page += pages
        return this
    }

    open fun display(transform: Function<E, Component>, commandPrefix: String?) {
        val offset = (page - 1) * pageSize
        var i = offset
        while (i < offset + pageSize) {
            if (i < entries.size) logDirect(transform.apply(entries[i])) else logDirect("--", ChatFormatting.DARK_GRAY)
            i++
        }
        val hasPrevPage = commandPrefix != null && validPage(page - 1)
        val hasNextPage = commandPrefix != null && validPage(page + 1)
        val prevPageComponent = Component.literal("<<")
        if (hasPrevPage) {
            prevPageComponent.setStyle(prevPageComponent.getStyle()
                .withClickEvent(ClickEvent.RunCommand(String.format("%s %d", commandPrefix, page - 1)))
                .withHoverEvent(HoverEvent.ShowText(Component.literal("Click to view previous page"))))
        } else {
            prevPageComponent.setStyle(prevPageComponent.getStyle().withColor(ChatFormatting.DARK_GRAY))
        }
        val nextPageComponent = Component.literal(">>")
        if (hasNextPage) {
            nextPageComponent.setStyle(nextPageComponent.getStyle()
                .withClickEvent(ClickEvent.RunCommand(String.format("%s %d", commandPrefix, page + 1)))
                .withHoverEvent(HoverEvent.ShowText(Component.literal("Click to view next page"))))
        } else {
            nextPageComponent.setStyle(nextPageComponent.getStyle().withColor(ChatFormatting.DARK_GRAY))
        }
        val pagerComponent = Component.literal("")
        pagerComponent.setStyle(pagerComponent.getStyle().withColor(ChatFormatting.GRAY))
        pagerComponent.append(prevPageComponent)
        pagerComponent.append(" | ")
        pagerComponent.append(nextPageComponent)
        pagerComponent.append(String.format(" %d/%d", page, getMaxPage()))
        logDirect(pagerComponent)
    }

    open fun display(transform: Function<E, Component>) {
        display(transform, null)
    }

    companion object {
        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, pagi: Paginator<T>, pre: Runnable?, transform: Function<T, Component>, commandPrefix: String?) {
            var page = 1
            consumer.requireMax(1)
            if (consumer.hasAny()) {
                page = consumer.getAs(Int::class.javaObjectType)
                if (!pagi.validPage(page)) {
                    throw CommandInvalidTypeException(consumer.consumed(), String.format("a valid page (1-%d)", pagi.getMaxPage()), consumer.consumed().getValue())
                }
            }
            pagi.skipPages(page - pagi.page)
            if (pre != null) pre.run()
            pagi.display(transform, commandPrefix)
        }

        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, elems: List<T>, pre: Runnable?, transform: Function<T, Component>, commandPrefix: String?) =
            paginate(consumer, Paginator(elems), pre, transform, commandPrefix)

        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, elems: Array<T>, pre: Runnable?, transform: Function<T, Component>, commandPrefix: String?) =
            paginate(consumer, elems.asList(), pre, transform, commandPrefix)

        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, pagi: Paginator<T>, transform: Function<T, Component>, commandPrefix: String?) =
            paginate(consumer, pagi, null, transform, commandPrefix)

        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, elems: List<T>, transform: Function<T, Component>, commandPrefix: String?) =
            paginate(consumer, Paginator(elems), null, transform, commandPrefix)

        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, elems: Array<T>, transform: Function<T, Component>, commandPrefix: String?) =
            paginate(consumer, elems.asList(), null, transform, commandPrefix)

        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, pagi: Paginator<T>, pre: Runnable?, transform: Function<T, Component>) =
            paginate(consumer, pagi, pre, transform, null)

        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, elems: List<T>, pre: Runnable?, transform: Function<T, Component>) =
            paginate(consumer, Paginator(elems), pre, transform, null)

        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, elems: Array<T>, pre: Runnable?, transform: Function<T, Component>) =
            paginate(consumer, elems.asList(), pre, transform, null)

        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, pagi: Paginator<T>, transform: Function<T, Component>) =
            paginate(consumer, pagi, null, transform, null)

        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, elems: List<T>, transform: Function<T, Component>) =
            paginate(consumer, Paginator(elems), null, transform, null)

        @JvmStatic
        @Throws(CommandException::class)
        fun <T> paginate(consumer: IArgConsumer, elems: Array<T>, transform: Function<T, Component>) =
            paginate(consumer, elems.asList(), null, transform, null)
    }
}
