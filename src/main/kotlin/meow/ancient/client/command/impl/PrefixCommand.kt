package meow.ancient.client.command.impl

import meow.ancient.client.command.Command
import meow.ancient.client.command.CommandManager
import meow.ancient.client.config.ConfigManager
import meow.ancient.client.util.other.ChatUtil

object PrefixCommand : Command(
    name = "prefix",
    description = "Change the client command prefix",
    syntax = "prefix <char>",
    aliases = listOf("p")
) {
    override fun execute(args: Array<String>) {
        if (args.isEmpty()) {
            ChatUtil.send("Current command prefix is '§d${CommandManager.prefix}§f'")
            return
        }

        val newPrefix = args[0].trim()
        if (newPrefix.isEmpty() || newPrefix.length > 2 || newPrefix.startsWith('/')) {
            ChatUtil.error("Invalid prefix '$newPrefix'! Prefix cannot be empty, longer than 2 characters, or start with '/'")
            return
        }

        val oldPrefix = CommandManager.prefix
        CommandManager.prefix = newPrefix
        ConfigManager.saveCurrentConfig()
        ChatUtil.success("Command prefix changed from '§7$oldPrefix§a' to '§d$newPrefix§a'")
    }
}
