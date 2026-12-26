package meow.ancient.module.modules.other

import meow.ancient.client.extensions.OTHER
import meow.ancient.client.extensions.mc
import meow.ancient.module.Module
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.components.AbstractSliderButton
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.layouts.LinearLayout
import net.minecraft.client.gui.screens.ConnectScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen
import net.minecraft.client.multiplayer.ServerData
import net.minecraft.client.multiplayer.resolver.ServerAddress
import net.minecraft.network.chat.Component
import java.lang.ref.WeakReference

object AutoReconnectModule : Module("AutoReconnect", OTHER) {
    private val delay = number("Delay", 5.0, 1.0, 120.0, 1.0, 0, "s")
    private var target: Target? = null

    private class Target(val parent: WeakReference<Screen>, val address: ServerAddress, val server: ServerData)

    fun remember(parent: Screen, address: ServerAddress, server: ServerData) {
        target = if (server.isRealm) null else Target(WeakReference(parent), address, server)
    }

    fun controls(parent: Screen): Controls? {
        val last = target ?: return null
        if (!mc.allowsMultiplayer() || mc.singleplayerServer != null) return null
        if (parent !is JoinMultiplayerScreen && last.parent.get() !== parent) return null
        return Controls(parent, last.address, last.server)
    }

    class Controls(private val parent: Screen, private val address: ServerAddress, private val server: ServerData) {
        private var deadline = 0L
        private var shown = -1L
        private var seconds = delay.getInt()
        private val reconnectButton = Button.builder(Component.literal("Reconnect")) { reconnect() }.width(200).build()
        private val toggleButton = Button.builder(Component.empty()) {
            toggle()
            update()
        }.width(200).build()
        private val slider = object : AbstractSliderButton(0, 0, 200, 20, Component.empty(), 0.0) {
            override fun applyValue() {
                delay.value = delay.min + value * (delay.max - delay.min)
                update()
            }

            override fun updateMessage() {
                message = Component.literal("Delay: ${delay.getInt()}s")
            }

            fun sync() {
                value = (delay.value - delay.min) / (delay.max - delay.min)
                updateMessage()
            }
        }
        val layout: LinearLayout = LinearLayout.vertical().spacing(2).apply {
            addChild(reconnectButton)
            addChild(toggleButton)
            addChild(slider)
        }

        init {
            slider.sync()
            update()
        }

        private fun reconnect() {
            deadline = 0L
            ConnectScreen.startConnecting(parent, mc, address, server, false, null)
        }

        fun update() {
            if (seconds != delay.getInt()) {
                seconds = delay.getInt()
                slider.sync()
                deadline = 0L
            }
            val enabled = isEnabled()
            if (shown < 0 || enabled != (shown > 0)) {
                val state = if (enabled) Component.literal("ON").withStyle(ChatFormatting.GREEN)
                            else Component.literal("OFF").withStyle(ChatFormatting.RED)
                toggleButton.message = Component.literal("AutoReconnect ").append(state)
            }
            if (!enabled) {
                deadline = 0L
                if (shown > 0) reconnectButton.message = Component.literal("Reconnect")
                shown = 0L
                return
            }
            val now = System.nanoTime()
            if (deadline == 0L) deadline = now + seconds * 1_000_000_000L
            if (now >= deadline) {
                reconnect()
                return
            }
            val remaining = (deadline - now + 999_999_999L) / 1_000_000_000L
            if (remaining == shown) return
            shown = remaining
            reconnectButton.message = Component.literal("Reconnect (${remaining}s)")
        }
    }
}
