package meow.ancient.client.command

import com.mojang.brigadier.context.StringRange
import com.mojang.brigadier.suggestion.Suggestion
import com.mojang.brigadier.suggestion.Suggestions
import meow.ancient.client.command.impl.EnchantCommand
import meow.ancient.client.command.impl.NbtCommand
import meow.ancient.client.config.ConfigManager
import meow.ancient.module.ModuleManager
import meow.ancient.client.extensions.Category
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.friend.FriendRepository
import meow.ancient.client.util.gps.Waypoints
import meow.ancient.client.util.macro.MacroRepository
import meow.ancient.client.util.target.TargetRepository
import meow.ancient.client.util.neuro.NeuroModel
import meow.ancient.module.setting.KeybindSetting
import net.minecraft.core.registries.BuiltInRegistries

object CommandSuggestionProvider {
    private val COMMON_KEYS = ('a'..'z').map(Char::toString) + ('0'..'9').map(Char::toString) +
        (1..24).map { "f$it" } + (1..8).map { "mouse$it" } + listOf(
            "none", "space", "rshift", "lshift", "rctrl", "lctrl", "ralt", "lalt",
            "tab", "enter", "caps", "up", "down", "left", "right", "del", "back", "grave"
        )

    fun getUsage(input: String): String? {
        val prefix = CommandManager.prefix
        if (!CommandManager.matchesPrefix(input, prefix)) return null
        val commandName = input.substring(prefix.length).trimStart().substringBefore(' ').removeSurrounding("\"")
        val cmd = CommandManager.getCommand(commandName) ?: return null
        return "Usage: $prefix${cmd.syntax}"
    }

    fun getSuggestions(input: String, cursor: Int): Suggestions? {
        val prefix = CommandManager.prefix
        if (!CommandManager.matchesPrefix(input, prefix)) return null
        val position = cursor.coerceIn(0, input.length)
        if (position < prefix.length) return Suggestions(StringRange.at(position), emptyList())

        val previous = ArrayList<String>()
        var start = prefix.length
        while (start < position) {
            if (input[start].isWhitespace()) {
                start++
                continue
            }
            val quoted = input[start] == '"'
            var end = start + if (quoted) 1 else 0
            while (end < input.length && if (quoted) input[end] != '"' else !input[end].isWhitespace()) end++
            val tokenEnd = end + if (quoted && end < input.length) 1 else 0
            if (position <= tokenEnd) break
            previous.add(input.substring(start + if (quoted) 1 else 0, end))
            start = tokenEnd
        }

        val quoted = start < position && input[start] == '"'
        val wordStart = start + if (quoted) 1 else 0
        val currentWord = input.substring(wordStart.coerceAtMost(position), position).removeSuffix("\"")
        var end = position
        if (quoted && position > start + 1 && input[position - 1] == '"') {
            end = position
        } else {
            while (end < input.length && if (quoted) input[end] != '"' else !input[end].isWhitespace()) end++
            if (quoted && end < input.length) end++
        }
        val range = StringRange.between(start, end)
        val candidates = if (previous.isEmpty()) {
            CommandManager.commands.flatMap { listOf(it.name) + it.aliases }
        } else {
            val command = CommandManager.getCommand(previous[0])
            val args = previous.drop(1)
            when (command?.name) {
                "help" -> if (args.isEmpty()) CommandManager.commands.flatMap { listOf(it.name) + it.aliases } else emptyList()
                "toggle" -> when (args.size) {
                    0 -> ModuleManager.modules.map { it.name }
                    1 -> listOf("on", "off")
                    else -> emptyList()
                }
                "list" -> if (args.isEmpty()) Category.entries.map { it.displayName } else emptyList()
                "bind" -> when (args.size) {
                    0 -> listOf("add", "set", "remove", "del", "delete", "clear", "list")
                    1 -> if (args[0].lowercase() in listOf("add", "set", "remove", "del", "delete")) {
                        ModuleManager.modules.map { it.name }
                    } else emptyList()
                    2 -> if (args[0].equals("add", true) || args[0].equals("set", true)) COMMON_KEYS else emptyList()
                    else -> emptyList()
                }
                "preset" -> when (args.size) {
                    0 -> listOf("load", "save", "create", "delete", "del", "remove", "clear", "list", "dir", "folder", "open")
                    1 -> if (args[0].lowercase() in listOf("load", "save", "create", "delete", "del", "remove")) {
                        ConfigManager.listConfigs()
                    } else emptyList()
                    else -> emptyList()
                }
                "nbt" -> when (args.size) {
                    0 -> listOf("get", "save", "load", "folder")
                    1 -> if (args[0].equals("load", true)) NbtCommand.savedNames() else emptyList()
                    else -> emptyList()
                }
                "enchant" -> when (args.size) {
                    0 -> listOf("clear", "all", "legal") + EnchantCommand.enchantmentIds().map {
                        if (':' in currentWord) it else it.removePrefix("minecraft:")
                    }
                    1 -> when (args[0].lowercase()) {
                        "clear" -> emptyList()
                        "all" -> listOf("legal", "all", "max", "0", "1", "255")
                        "legal" -> listOf("legal", "max", "0", "1", "255")
                        else -> listOf("0", "1", "255")
                    }
                    2 -> if (args[0].equals("all", true) && args[1].lowercase() in listOf("all", "legal")) {
                        listOf("legal", "max", "0", "1", "255")
                    } else emptyList()
                    else -> emptyList()
                }
                "give" -> if (args.isEmpty() || args.size == 1 && args[0] in listOf("@s", "@p")) {
                    val ids = BuiltInRegistries.ITEM.keySet().asSequence().map {
                        if (':' in currentWord) it.toString() else it.toString().removePrefix("minecraft:")
                    }
                    val actions = if (args.isEmpty()) listOf("copy") else emptyList()
                    actions + ids.filter { it.startsWith(currentWord, true) }.take(60).toList()
                } else emptyList()
                "macro" -> when (args.size) {
                    0 -> listOf("add", "remove", "del", "delete", "clear", "list")
                    1 -> when (args[0].lowercase()) {
                        "add" -> COMMON_KEYS
                        "remove", "del", "delete" -> MacroRepository.macros.map { KeybindSetting.formatKey(it.key).lowercase() }
                        else -> emptyList()
                    }
                    else -> emptyList()
                }
                "gps" -> if (args.isEmpty()) listOf("off") else emptyList()
                "way" -> when (args.size) {
                    0 -> listOf("add", "list", "del", "gps", "clear")
                    1 -> when (args[0].lowercase()) {
                        "del", "delete", "remove", "gps" -> Waypoints.points.map { it.name }
                        else -> emptyList()
                    }
                    else -> emptyList()
                }
                "friend" -> when (args.size) {
                    0 -> listOf("add", "remove", "del", "delete", "clear", "list")
                    1 -> when (args[0].lowercase()) {
                        "add" -> mc.level?.players()?.map { it.name.string } ?: emptyList()
                        "remove", "del", "delete" -> FriendRepository.friends.map { it.name }
                        else -> emptyList()
                    }
                    else -> emptyList()
                }
                "target" -> when (args.size) {
                    0 -> listOf("add", "remove", "del", "delete", "clear", "list")
                    1 -> when (args[0].lowercase()) {
                        "add" -> mc.level?.players()?.map { it.name.string } ?: emptyList()
                        "remove", "del", "delete" -> TargetRepository.targets
                        else -> emptyList()
                    }
                    else -> emptyList()
                }
                "staff" -> when (args.size) {
                    0 -> listOf("add", "remove", "del", "delete", "clear", "list")
                    1 -> when (args[0].lowercase()) {
                        "add" -> mc.connection?.onlinePlayers?.map { it.profile.name() } ?: emptyList()
                        "remove", "del", "delete" -> meow.ancient.client.util.staff.StaffRepository.staffList
                        else -> emptyList()
                    }
                    else -> emptyList()
                }
                "neuro" -> when (args.size) {
                    0 -> listOf("status", "list", "models", "load", "dir", "train", "record", "rec", "stop", "data", "why")
                    1 -> when (args[0].lowercase()) {
                        "load", "train" -> NeuroModel.listModels()
                        "record", "rec" -> try {
                            java.nio.file.Files.list(NeuroModel.getDataDir()).use { files ->
                                files.filter { java.nio.file.Files.isRegularFile(it) && it.fileName.toString().endsWith(".csv") }
                                    .map { it.fileName.toString().removeSuffix(".csv") }.sorted().toList()
                            }
                        } catch (_: Exception) {
                            emptyList()
                        }
                        else -> emptyList()
                    }
                    2 -> if (args[0].equals("train", ignoreCase = true)) listOf("auto", "100", "400") else emptyList()
                    else -> emptyList()
                }
                "mine" -> if (args.isEmpty()) {
                    val ids = BuiltInRegistries.BLOCK.keySet().asSequence().map {
                        if (currentWord.contains(':')) it.toString() else it.toString().removePrefix("minecraft:")
                    }
                    listOf("stop") + ids.filter { it.startsWith(currentWord, true) }.take(60).toList()
                } else emptyList()
                "goto", "elytra" -> when {
                    args.isEmpty() -> listOf("stop", "~")
                    args.size == 1 || command.name == "goto" && args.size == 2 -> listOf("~")
                    else -> emptyList()
                }
                "fly" -> when (args.size) {
                    0 -> listOf("stop", "~")
                    1, 2 -> listOf("~")
                    3 -> listOf("0.5", "1.5", "3.0")
                    else -> emptyList()
                }
                "tp" -> when (args.size) {
                    0 -> mc.level?.players()?.filter { it !== mc.player }?.map { it.name.string } ?: emptyList()
                    1 -> if (args[0].toDoubleOrNull() == null) {
                        listOf("simple", "bypass", "step", "vault", "wind")
                    } else emptyList()
                    3 -> listOf("simple", "bypass", "step", "vault", "wind")
                    else -> emptyList()
                }
                "hclip" -> when (args.size) {
                    1 -> listOf("simple", "bypass", "step", "vault", "wind")
                    else -> emptyList()
                }
                "vclip" -> when (args.size) {
                    1 -> listOf("simple", "bypass", "step", "vault")
                    else -> emptyList()
                }
                else -> emptyList()
            }
        }
        val matches = candidates.distinct().filter { it.startsWith(currentWord, ignoreCase = true) }.map {
            Suggestion(range, if (quoted || it.any(Char::isWhitespace)) "\"$it\"" else it)
        }
        return Suggestions.create(input, matches)
    }
}
