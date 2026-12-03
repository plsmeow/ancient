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

package meow.ancient.client.navigation.baritone.api.utils

import meow.ancient.client.gui.material.M3Palette
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.utils.gui.BaritoneToast
import meow.ancient.client.util.other.color.Color4b
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.chat.GuiMessageTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.TextColor

interface Helper {
    fun logToast(title: Component, message: Component) {
        val client: Minecraft? = Minecraft.getInstance()
        client?.execute { BaritoneAPI.getSettings().toaster.value.accept(title, message) }
    }
    fun logToast(title: String, message: String) = logToast(Component.literal(title), Component.literal(message))
    fun logToast(message: String) = logToast(getPrefix(), Component.literal(message))
    fun logNotification(message: String) = logNotification(message, false)
    fun logNotification(message: String, error: Boolean) {
        if (BaritoneAPI.getSettings().desktopNotifications.value) logNotificationDirect(message, error)
    }
    fun logNotificationDirect(message: String) = logNotificationDirect(message, false)
    fun logNotificationDirect(message: String, error: Boolean) {
        val client: Minecraft? = Minecraft.getInstance()
        client?.execute { BaritoneAPI.getSettings().notifier.value.accept(message, error) }
    }
    fun logDebug(message: String) {
        if (!BaritoneAPI.getSettings().chatDebug.value) return
        logDirect(message, false)
    }
    fun logDirect(logAsToast: Boolean, vararg components: Component) {
        val theme = M3Theme.current
        val component = Component.literal("")
        if (!logAsToast && !BaritoneAPI.getSettings().useMessageTag.value) {
            component.append(getPrefix())
            component.append(Component.literal(" ").setStyle(Style.EMPTY.withColor(theme.outline.toTextColor())))
        }
        for (entry in components) {
            component.append(rethemeComponent(entry, theme))
        }
        if (logAsToast) logToast(getPrefix(), component)
        else {
            val client: Minecraft? = Minecraft.getInstance()
            client?.execute { BaritoneAPI.getSettings().logger.value.accept(component) }
        }
    }
    fun logDirect(vararg components: Component) = logDirect(BaritoneAPI.getSettings().logAsToast.value, *components)
    fun logDirect(message: String, color: ChatFormatting, logAsToast: Boolean) {
        val theme = M3Theme.current
        val baseColor = themeColor(color, theme)
        for (line in message.split('\n')) {
            logDirect(logAsToast, formatMessage(line.replace("\t", "    "), theme, baseColor))
        }
    }
    fun logDirect(message: String, color: ChatFormatting) = logDirect(message, color, BaritoneAPI.getSettings().logAsToast.value)
    fun logDirect(message: String, logAsToast: Boolean) {
        val theme = M3Theme.current
        for (line in message.split('\n')) {
            logDirect(logAsToast, formatMessage(line.replace("\t", "    "), theme, theme.onSurface))
        }
    }
    fun logDirect(message: String) = logDirect(message, BaritoneAPI.getSettings().logAsToast.value)
    fun logUnhandledException(exception: Throwable) {
        HELPER.logDirect("An unhandled navigation exception occurred. Check the game log for details.", ChatFormatting.RED)
        exception.printStackTrace()
    }

    companion object {
        @JvmField val HELPER: Helper = object : Helper {}
        @JvmField val mc: Minecraft? = Minecraft.getInstance()
        @JvmField val MESSAGE_TAG = GuiMessageTag(M3Theme.current.primary.argb and 0x00FFFFFF, null, Component.literal("Ancient message."), "Ancient")

        @JvmStatic fun getPrefix(): Component {
            val theme = M3Theme.current
            val brackets = Style.EMPTY.withColor(theme.outline.toTextColor())
            val label = if (BaritoneAPI.getSettings().shortBaritonePrefix.value) "A" else "Ancient"
            return Component.literal("[").setStyle(brackets)
                .append(Component.literal(label).setStyle(Style.EMPTY.withColor(theme.primary.toTextColor())))
                .append(Component.literal("]").setStyle(brackets))
        }

        internal fun themeColor(formatting: ChatFormatting?, theme: M3Palette = M3Theme.current): Color4b = when (formatting) {
            ChatFormatting.BLACK, ChatFormatting.DARK_GRAY -> theme.outline
            ChatFormatting.DARK_BLUE, ChatFormatting.DARK_PURPLE, ChatFormatting.BLUE, ChatFormatting.LIGHT_PURPLE -> theme.primary
            ChatFormatting.DARK_GREEN, ChatFormatting.GOLD, ChatFormatting.GREEN, ChatFormatting.YELLOW -> theme.tertiary
            ChatFormatting.DARK_AQUA, ChatFormatting.AQUA -> theme.secondary
            ChatFormatting.DARK_RED, ChatFormatting.RED -> theme.error
            ChatFormatting.GRAY -> theme.onSurfaceVariant
            else -> theme.onSurface
        }

        private fun rethemeStyle(style: Style, theme: M3Palette, defaultColor: TextColor): Style {
            val mappedColor = when (val current = style.color) {
                null -> defaultColor
                else -> VANILLA_COLORS[current.value]?.let { themeColor(it, theme).toTextColor() } ?: current
            }
            var updated = style.withColor(mappedColor)
            val hover = updated.hoverEvent
            if (hover is HoverEvent.ShowText) {
                updated = updated.withHoverEvent(HoverEvent.ShowText(rethemeComponent(hover.value(), theme, theme.onSurface)))
            }
            return updated
        }

        private fun rethemeComponent(component: Component, theme: M3Palette, inheritedColor: Color4b = theme.onSurface): MutableComponent {
            val style = rethemeStyle(component.style, theme, inheritedColor.toTextColor())
            val nextInherited = style.color?.let { Color4b(it.value or (0xFF shl 24)) } ?: inheritedColor
            val copy = component.plainCopy().setStyle(style)
            for (sibling in component.siblings) {
                copy.append(rethemeComponent(sibling, theme, nextInherited))
            }
            return copy
        }

        private fun formatMessage(message: String, theme: M3Palette, color: Color4b): Component {
            val defaultStyle = Style.EMPTY.withColor(color.toTextColor())
            var index = message.indexOf('§')
            if (index < 0) return Component.literal(message).setStyle(defaultStyle)
            val result = Component.empty()
            var style = defaultStyle
            var start = 0
            while (index < message.length - 1) {
                if (message[index] != '§') {
                    index++
                    continue
                }
                val nextStyle = when (message[index + 1].lowercaseChar()) {
                    '0', '8' -> Style.EMPTY.withColor(theme.outline.toTextColor())
                    '1', '5', '9', 'd' -> Style.EMPTY.withColor(theme.primary.toTextColor())
                    '2', '6', 'a', 'e' -> Style.EMPTY.withColor(theme.tertiary.toTextColor())
                    '3', 'b' -> Style.EMPTY.withColor(theme.secondary.toTextColor())
                    '4', 'c' -> Style.EMPTY.withColor(theme.error.toTextColor())
                    '7' -> Style.EMPTY.withColor(theme.onSurfaceVariant.toTextColor())
                    'f' -> Style.EMPTY.withColor(theme.onSurface.toTextColor())
                    'k' -> style.withObfuscated(true)
                    'l' -> style.withBold(true)
                    'm' -> style.withStrikethrough(true)
                    'n' -> style.withUnderlined(true)
                    'o' -> style.withItalic(true)
                    'r' -> defaultStyle
                    else -> {
                        index++
                        continue
                    }
                }
                if (index > start) result.append(Component.literal(message.substring(start, index)).setStyle(style))
                style = nextStyle
                index += 2
                start = index
            }
            if (start < message.length) result.append(Component.literal(message.substring(start)).setStyle(style))
            return result
        }
    }
}

private val VANILLA_COLORS: Map<Int, ChatFormatting> = buildMap {
    for (formatting in ChatFormatting.entries) {
        val color = TextColor.fromLegacyFormat(formatting) ?: continue
        put(color.value, formatting)
    }
}
