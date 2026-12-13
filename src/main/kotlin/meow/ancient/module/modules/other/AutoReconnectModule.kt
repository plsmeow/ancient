package meow.ancient.module.modules.other

import meow.ancient.client.extensions.OTHER
import meow.ancient.client.extensions.mc
import meow.ancient.module.Module
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.ConnectScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen
import net.minecraft.client.multiplayer.ServerData
import net.minecraft.client.multiplayer.resolver.ServerAddress
import net.minecraft.network.chat.Component
import java.lang.ref.WeakReference

object AutoReconnectModule : Module("AutoReconnect", OTHER) {
    private val delay by number("Delay", 5.0, 1.0, 120.0, 1.0, 0, "s")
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
        val button: Button = Button.builder(Component.empty()) {
            toggle()
            update()
        }.width(200).build()

        init { update() }

        fun update() {
            val now = System.nanoTime()
            if (!isEnabled()) {
                deadline = 0L
                if (shown != 0L) button.message = Component.literal("AutoReconnect: выкл.")
                shown = 0L
                return
            }
            if (deadline == 0L) deadline = now + delay.toLong() * 1_000_000_000L
            if (now >= deadline) {
                deadline = 0L
                ConnectScreen.startConnecting(parent, mc, address, server, false, null)
                return
            }
            val seconds = (deadline - now + 999_999_999L) / 1_000_000_000L
            if (seconds == shown) return
            shown = seconds
            button.message = Component.literal("AutoReconnect: вкл. • через $seconds с")
        }
    }
}
