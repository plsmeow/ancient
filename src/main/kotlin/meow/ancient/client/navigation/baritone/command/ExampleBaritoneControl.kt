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

package meow.ancient.client.navigation.baritone.command

import meow.ancient.client.command.BaritoneSuggestionProvider
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.command.ClientCommandRouter
import meow.ancient.client.navigation.BaritoneIntegration
import meow.ancient.module.modules.render.HideModule
import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.command.IBaritoneChatControl.Companion.FORCE_COMMAND_PREFIX
import meow.ancient.client.navigation.baritone.api.command.exception.CommandNotEnoughArgumentsException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandNotFoundException
import meow.ancient.client.navigation.baritone.api.command.manager.ICommandManager
import meow.ancient.client.navigation.baritone.api.event.events.ChatEvent
import meow.ancient.client.navigation.baritone.api.event.events.TabCompleteEvent
import meow.ancient.client.navigation.baritone.api.utils.Helper
import meow.ancient.client.navigation.baritone.behavior.Behavior
import meow.ancient.client.navigation.baritone.command.argument.ArgConsumer
import meow.ancient.client.navigation.baritone.command.manager.CommandManager
import com.mojang.blaze3d.Blaze3D
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import java.net.URI
import java.util.Locale
import java.util.stream.Stream

open class ExampleBaritoneControl(baritone: Baritone) : Behavior(baritone), Helper {
    private val manager: ICommandManager = baritone.getCommandManager()
    override fun onSendChatMessage(event: ChatEvent) {
        val msg = event.getMessage()
        if (msg.startsWith(FORCE_COMMAND_PREFIX)) {
            event.cancel()
            if (HideModule.isActive) return
            val command = msg.substring(FORCE_COMMAND_PREFIX.length)
            if (!runCommand(command) && command.isNotBlank()) CommandNotFoundException(CommandManager.expand(command).first()).handle(null, null)
            return
        }
        if (HideModule.isActive || ClientCommandRouter.route(msg) != null) return
        if ((settings.chatControl.value || settings.chatControlAnyway.value) && runCommand(msg)) event.cancel()
    }

    open fun runCommand(msg: String): Boolean = !HideModule.isActive && dispatchBaritone(manager, msg)
    override fun onPreTabComplete(event: TabCompleteEvent) {
        if (HideModule.isActive || !settings.prefixControl.value) return
        val prefix = event.prefix
        val commandPrefix = settings.prefix.value
        if (!prefix.startsWith(commandPrefix)) return
        val msg = prefix.substring(commandPrefix.length)
        val root = msg.none(BaritoneSuggestionProvider::isSeparator)
        tabComplete(msg).use { stream ->
            event.completions = (if (root) stream.map { commandPrefix + it } else stream).toArray { arrayOfNulls<String>(it) }
        }
    }
    open fun tabComplete(msg: String): Stream<String> = try {
        BaritoneSuggestionProvider.complete(manager, msg)
    } catch (_: Exception) {
        Stream.empty()
    }
    companion object {
        private val settings = BaritoneAPI.getSettings()

        private fun logRanCommand(command: String, rest: String) {
            if (!settings.echoCommands.value) return
            val msg = command + rest
            val display = if (settings.censorRanCommands.value) command + " ..." else msg
            val theme = M3Theme.current
            val component = Component.literal("> ").setStyle(Style.EMPTY.withColor(theme.outline.toTextColor()))
                .append(Component.literal(display).setStyle(Style.EMPTY.withColor(theme.secondary.toTextColor())))
            component.style = component.style
                .withHoverEvent(HoverEvent.ShowText(Component.literal("Click to rerun command")))
                .withClickEvent(ClickEvent.RunCommand(FORCE_COMMAND_PREFIX + msg))
            Helper.HELPER.logDirect(component)
        }

        internal fun startsNavigation(name: String, firstArg: String?): Boolean = when (name) {
            "goto", "come", "path", "mine", "explore", "farm", "follow", "pickup", "build", "litematica", "schematica", "fly", "surface", "tunnel", "axis", "thisway", "invert", "home", "click" -> true
            "elytra" -> firstArg == null
            "goal" -> firstArg !in listOf("reset", "clear", "none")
            "waypoints" -> firstArg?.lowercase(Locale.US) in listOf("goal", "g", "goto")
            "sel" -> firstArg?.lowercase(Locale.US) in listOf("set", "fill", "s", "f", "walls", "w", "shell", "shl", "sphere", "sph", "hsphere", "hsph", "cylinder", "cyl", "hcylinder", "hcyl", "cleararea", "ca", "replace", "r", "paste", "p")
            else -> false
        }

        @JvmStatic fun dispatchBaritone(manager: ICommandManager, msg: String): Boolean {
            if (HideModule.isActive) return false
            if (msg.trim().equals("damn", true)) {
                Helper.HELPER.logDirect("daniel")
                return false
            }
            if (msg.trim().equals("orderpizza", true)) {
                try { Blaze3D.openUri(URI.create("https://www.dominos.com/en/pages/order/")) } catch (_: Exception) { }
                return false
            }
            if (msg.isEmpty()) return dispatchBaritone(manager, "help")
            val pair = CommandManager.expand(msg)
            val command = pair.first()
            val rest = msg.substring(command.length)
            val argc = ArgConsumer(manager, pair.second())
            if (!argc.hasAny()) {
                val setting = settings.byLowerName[command.lowercase(Locale.US)]
                if (setting != null) {
                    logRanCommand(command, rest)
                    manager.execute(if (setting.getValueClass() == Boolean::class.javaObjectType) "set toggle ${setting.getName()}" else "set ${setting.getName()}")
                    return true
                }
            } else if (argc.hasExactlyOne()) {
                val setting = settings.byLowerName[command.lowercase(Locale.US)]
                if (setting != null && !setting.isJavaOnly()) {
                    logRanCommand(command, rest)
                    try { manager.execute("set ${setting.getName()} ${argc.getString()}") } catch (_: CommandNotEnoughArgumentsException) { }
                    return true
                }
            }
            val registered = manager.getCommand(command)
            if (registered != null) {
                logRanCommand(command, rest)
                if (startsNavigation(registered.getNames()[0], pair.second().firstOrNull()?.getValue())) {
                    val reason = BaritoneIntegration.blockingReason()
                    if (reason != null) {
                        Helper.HELPER.logDirect(reason, ChatFormatting.RED)
                        return true
                    }
                }
            }
            return manager.execute(msg)
        }
    }
}
