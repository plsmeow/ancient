package meow.ancient.client.command

import meow.ancient.client.command.impl.*
import meow.ancient.client.interfaces.ILoadable
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.event.EventManager
import meow.ancient.event.events.PacketSendEvent
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket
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
            BaritonePrefixCommand,
            VClipCommand,
            HClipCommand,
            SayCommand,
            MacroCommand,
            FriendCommand,
            TargetCommand,
            StaffCommand,
            NeuroCommand,
            GpsCommand,
            TpCommand
        )
        EventManager.register(this)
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

    internal fun commandName(input: String, offset: Int): String? {
        var start = offset
        while (start < input.length && input[start].isWhitespace()) start++
        val match = tokenPattern.find(input, start) ?: return null
        return match.groups[1]?.value ?: match.groups[2]?.value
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

        val tokens = parseTokens(trimmed)
        if (tokens.isEmpty()) return

        val cmdName = tokens[0]
        val args = if (tokens.size > 1) tokens.subList(1, tokens.size).toTypedArray() else emptyArray()

        val command = getCommand(cmdName)
        if (command != null) {
            try {
                command.execute(args)
            } catch (e: Exception) {
                ChatUtil.error("Error executing command '$cmdName': ${e.message}")
                e.printStackTrace()
            }
        } else {
            ChatUtil.error("Unknown command '$cmdName'. Type '${prefix}help' or '${prefix}?' for available commands.")
        }
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        val input = when (val packet = event.packet) {
            is ServerboundChatPacket -> packet.message
            is ServerboundChatCommandPacket -> packet.command
            is ServerboundChatCommandSignedPacket -> packet.command
            else -> return
        }
        if (ClientCommandRouter.route(input) != null) {
            event.cancel = true
            ClientCommandRouter.execute(input)
        }
    }
}
