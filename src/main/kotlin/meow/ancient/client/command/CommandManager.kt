package meow.ancient.client.command

import meow.ancient.client.command.impl.*
import meow.ancient.client.interfaces.ILoadable
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.client.util.pathfinder.NavigationManager
import meow.ancient.event.EventManager
import meow.ancient.event.events.PacketSendEvent
import meow.ancient.module.modules.render.HideModule
import net.minecraft.network.protocol.game.ServerboundChatPacket
import sweetie.evaware.flora.api.Commando

object CommandManager : ILoadable {
    var prefix: String = "."
    private val tokenPattern = Regex("\"([^\"]*)\"|(\\S+)")

    val commands: MutableList<Command> = ArrayList()

    override fun load() {
        commands.clear()
        add(
            HelpCommand,
            BindCommand,
            PresetCommand,
            ToggleCommand,
            ListCommand,
            PrefixCommand,
            VClipCommand,
            HClipCommand,
            SayCommand,
            NbtCommand,
            OreDumpCommand,
            EnchantCommand,
            GiveCommand,
            MacroCommand,
            FriendCommand,
            TargetCommand,
            StaffCommand,
            NeuroCommand,
            GpsCommand,
            WayCommand,
            FlyCommand,
            GotoCommand,
            MineCommand,
            ElytraCommand,
            StopCommand,
            TpCommand
        )
        EventManager.register(this)
        EventManager.register(FlyCommand)
        EventManager.register(NavigationManager)
    }

    private fun add(vararg command: Command) {
        commands.addAll(command)
    }

    fun getCommand(name: String): Command? {
        val lower = name.lowercase()
        return commands.firstOrNull { cmd ->
            cmd.name.equals(lower, ignoreCase = true) || cmd.aliases.any { it.equals(lower, ignoreCase = true) }
        }
    }

    fun parseTokens(input: String): List<String> {
        val tokens = ArrayList<String>()
        val matcher = tokenPattern.findAll(input)
        for (match in matcher) {
            tokens.add(match.groups[1]?.value ?: match.groups[2]!!.value)
        }
        return tokens
    }

    fun execute(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed == "?" || trimmed == "??") {
            HelpCommand.execute(emptyArray())
            return
        }

        val first = tokenPattern.find(trimmed) ?: return
        val cmdName = first.value.removeSurrounding("\"")

        val command = getCommand(cmdName)
        if (command != null) {
            try {
                val input = trimmed.substring(first.range.last + 1).trimStart()
                command.execute(command.parseArguments(input))
            } catch (e: Exception) {
                ChatUtil.error("Error executing command '$cmdName': ${e.message}")
                e.printStackTrace()
            }
        } else {
            ChatUtil.error("Unknown command '$cmdName'. Type '${prefix}help' or '${prefix}?' for available commands.")
        }
    }

    fun matchesPrefix(input: String, prefix: String): Boolean =
        prefix.isNotEmpty() && !input.startsWith('/') && input.startsWith(prefix)

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        if (HideModule.isActive) return
        val packet = event.packet as? ServerboundChatPacket ?: return
        val currentPrefix = prefix
        if (!matchesPrefix(packet.message, currentPrefix)) return
        event.cancel = true
        execute(packet.message.substring(currentPrefix.length))
    }
}
