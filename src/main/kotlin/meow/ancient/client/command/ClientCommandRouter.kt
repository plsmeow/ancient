package meow.ancient.client.command

import com.mojang.brigadier.suggestion.Suggestions
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.command.IBaritoneChatControl.Companion.FORCE_COMMAND_PREFIX
import meow.ancient.client.navigation.baritone.api.command.exception.CommandNotFoundException
import meow.ancient.client.navigation.baritone.api.event.events.ChatEvent
import meow.ancient.client.navigation.baritone.command.ExampleBaritoneControl
import meow.ancient.client.navigation.baritone.command.manager.CommandManager as BaritoneCommandManager
import meow.ancient.module.modules.render.HideModule

enum class CommandRoute { ANCIENT, BARITONE }

object ClientCommandRouter {
    internal data class Match(val route: CommandRoute, val prefix: String)

    private fun baritonePrefix(): String? {
        val settings = BaritoneAPI.getSettings()
        return if (settings.prefixControl.value) settings.prefix.value else null
    }

    internal fun match(input: String, ancient: String, baritone: String?, registeredAncient: (String) -> Boolean = { CommandManager.getCommand(it) != null }): Match? {
        val matchesAncient = ancient.isNotEmpty() && input.startsWith(ancient)
        val matchesBaritone = !baritone.isNullOrEmpty() && input.startsWith(baritone)
        if (!matchesBaritone) return if (matchesAncient) Match(CommandRoute.ANCIENT, ancient) else null
        val baritonePrefix = baritone
        if (matchesAncient && (ancient.length > baritonePrefix.length ||
                ancient == baritonePrefix && CommandManager.commandName(input, ancient.length)?.let(registeredAncient) == true)) {
            return Match(CommandRoute.ANCIENT, ancient)
        }
        return Match(CommandRoute.BARITONE, baritonePrefix)
    }

    private fun match(input: String): Match? = when {
        input.startsWith(FORCE_COMMAND_PREFIX) -> Match(CommandRoute.BARITONE, FORCE_COMMAND_PREFIX)
        HideModule.isActive -> null
        else -> match(input, CommandManager.prefix, baritonePrefix())
    }

    @JvmStatic fun route(input: String): CommandRoute? = match(input)?.route

    @JvmStatic fun execute(input: String): Boolean {
        val match = match(input) ?: return false
        val raw = input.substring(match.prefix.length)
        when (match.route) {
            CommandRoute.ANCIENT -> CommandManager.execute(raw)
            CommandRoute.BARITONE -> if (!HideModule.isActive) {
                if (!executeBaritone(raw) && raw.isNotBlank()) {
                    CommandNotFoundException(BaritoneCommandManager.expand(raw).first()).handle(null, null)
                }
            }
        }
        return true
    }

    @JvmStatic fun executeForced(input: String): Boolean = input.startsWith(FORCE_COMMAND_PREFIX) && execute(input)

    @JvmStatic fun executeBaritone(rawInput: String): Boolean = !HideModule.isActive &&
        ExampleBaritoneControl.dispatchBaritone(BaritoneAPI.getProvider().getPrimaryBaritone().getCommandManager(), rawInput)

    @JvmStatic fun handleOutgoingChat(input: String): Boolean {
        if (route(input) != null) {
            execute(input)
            return true
        }
        return notifyUnprefixedChat(input)
    }

    internal fun notifyUnprefixedChat(input: String): Boolean {
        if (HideModule.isActive) return false
        val event = ChatEvent(input)
        BaritoneAPI.getProvider().getPrimaryBaritone().getGameEventHandler().onSendChatMessage(event)
        return event.isCancelled()
    }

    @JvmStatic fun suggestionScope(): Pair<String, String?>? =
        if (HideModule.isActive) null else Pair(CommandManager.prefix, baritonePrefix())

    @JvmStatic fun suggestions(input: String, cursor: Int): Suggestions? {
        val match = match(input) ?: return null
        if (match.prefix == FORCE_COMMAND_PREFIX) return null
        val primary = when (match.route) {
            CommandRoute.ANCIENT -> CommandSuggestionProvider.getSuggestions(input, cursor)
            CommandRoute.BARITONE -> BaritoneSuggestionProvider.suggestions(input, cursor, match.prefix)
        }
        val position = cursor.coerceIn(0, input.length)
        if (position < match.prefix.length || match.prefix != CommandManager.prefix || match.prefix != baritonePrefix()) return primary
        val rootEnd = BaritoneSuggestionProvider.tokenRange(input, match.prefix.length, match.prefix.length).end
        if (position > rootEnd) return primary
        val secondary = when (match.route) {
            CommandRoute.ANCIENT -> BaritoneSuggestionProvider.suggestions(input, cursor, match.prefix)
            CommandRoute.BARITONE -> CommandSuggestionProvider.getSuggestions(input, cursor)
        }
        return Suggestions.merge(input, listOfNotNull(primary, secondary))
    }

    @JvmStatic fun usage(input: String): String? {
        val match = match(input) ?: return null
        if (match.prefix == FORCE_COMMAND_PREFIX) return null
        return when (match.route) {
            CommandRoute.ANCIENT -> CommandSuggestionProvider.getUsage(input)
            CommandRoute.BARITONE -> BaritoneSuggestionProvider.usage(input, match.prefix)
        }
    }
}
