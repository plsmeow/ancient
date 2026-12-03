package meow.ancient.client.command

import com.mojang.brigadier.context.StringRange
import com.mojang.brigadier.suggestion.Suggestion
import com.mojang.brigadier.suggestion.Suggestions
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import meow.ancient.client.navigation.baritone.api.command.manager.ICommandManager
import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil
import meow.ancient.client.navigation.baritone.command.argument.CommandArguments
import meow.ancient.client.navigation.baritone.command.manager.CommandManager
import java.util.Locale
import java.util.stream.Stream

object BaritoneSuggestionProvider {
    internal fun isSeparator(char: Char): Boolean = when (char) {
        ' ', '\t', '\n', '\u000B', '\u000C', '\r' -> true
        else -> false
    }

    internal fun tokenRange(input: String, cursor: Int, prefixLength: Int): StringRange {
        if (cursor > prefixLength && isSeparator(input[cursor - 1])) return StringRange.at(cursor)
        var start = cursor
        while (start > prefixLength && !isSeparator(input[start - 1])) start--
        var end = cursor
        while (end < input.length && !isSeparator(input[end])) end++
        return StringRange.between(start, end)
    }

    internal fun suggestions(input: String, cursor: Int, prefix: String): Suggestions =
        suggestions(input, cursor, prefix) { raw -> complete(manager(), raw) }

    internal fun suggestions(input: String, cursor: Int, prefix: String, complete: (String) -> Stream<String>): Suggestions {
        val position = cursor.coerceIn(0, input.length)
        if (position < prefix.length) return Suggestions(StringRange.at(position), emptyList())
        val range = tokenRange(input, position, prefix.length)
        return try {
            val matches = complete(input.substring(prefix.length, position)).use { stream ->
                stream.map { Suggestion(range, it) }.toList()
            }
            Suggestions.create(input, matches)
        } catch (_: Exception) {
            Suggestions(range, emptyList())
        }
    }

    internal fun complete(manager: ICommandManager, raw: String): Stream<String> {
        val split = raw.indexOfFirst(::isSeparator)
        if (split < 0) return TabCompleteHelper().addCommands(manager).addSettings().filterPrefix(raw).stream()

        val setting = BaritoneAPI.getSettings().byLowerName[raw.substring(0, split).lowercase(Locale.US)]
        if (setting != null && !setting.isJavaOnly()) {
            val args = CommandArguments.from(raw.substring(split), true)
            if (args.size == 1) {
                if (setting.getValueClass() == Boolean::class.javaObjectType) {
                    val helper = TabCompleteHelper()
                    if (setting.value as Boolean) helper.append("true", "false") else helper.append("false", "true")
                    return helper.filterPrefix(args[0].getValue()).stream()
                }
                return Stream.of(SettingsUtil.settingValueToString(setting))
            }
        }
        return manager.tabComplete(raw)
    }

    internal fun usage(input: String, prefix: String): String? {
        val label = CommandManager.expand(input.substring(prefix.length)).first()
        if (label.isEmpty()) return null
        val command = manager().getCommand(label) ?: return null
        val syntax = command.getLongDesc().firstOrNull { it.startsWith("> ") }
            ?.removePrefix("> ")?.substringBefore(" - ") ?: command.getNames()[0]
        return "Usage: $prefix$syntax"
    }

    private fun manager(): ICommandManager = BaritoneAPI.getProvider().getPrimaryBaritone().getCommandManager()
}
