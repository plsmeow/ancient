package meow.ancient.module.modules.other

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.extensions.OTHER
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.gps.Waypoints
import meow.ancient.module.Module
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.StringUtil

object BetterChatModule : Module("BetterChat", OTHER) {
    private val copy by boolean("Ctrl + Left Click Copy", true)
    private val paste by boolean("Right Click Paste", true)
    private val waypoint by boolean("Ctrl + Middle Click Waypoint", true)
    private val stack by boolean("Stack Messages", true).addListener {
        if (isEnabled()) refreshChat()
    }

    interface MessageLookup {
        fun ancientMessageAt(x: Double, y: Double): Component?
    }

    override fun onEnable() {
        if (stack) refreshChat()
    }

    override fun onDisable() {
        if (stack) refreshChat()
    }

    private fun refreshChat() {
        safeRun { mc.gui.hud.chat.rescaleChat() }
    }

    fun stackMessages() = isEnabled() && stack

    fun handleClick(screen: ChatScreen, event: MouseButtonEvent): Boolean {
        if (!isEnabled()) return false
        val button = event.button()
        when (button) {
            InputConstants.MOUSE_BUTTON_LEFT -> if (!copy || !event.hasControlDown()) return false
            InputConstants.MOUSE_BUTTON_RIGHT -> if (!paste) return false
            InputConstants.MOUSE_BUTTON_MIDDLE -> if (!waypoint || !event.hasControlDown()) return false
            else -> return false
        }

        val chat = mc.gui.hud.getChat() as MessageLookup
        val message = chat.ancientMessageAt(event.x(), event.y()) ?: return false
        val text = ChatFormatting.stripFormatting(message.string) ?: return false
        when (button) {
            InputConstants.MOUSE_BUTTON_LEFT -> mc.keyboardHandler.setClipboard(text)
            InputConstants.MOUSE_BUTTON_RIGHT -> screen.insertText(StringUtil.filterText(text.replace('\n', ' ')), true)
            InputConstants.MOUSE_BUTTON_MIDDLE -> return Waypoints.addFromChat(text)
        }
        return true
    }
}
