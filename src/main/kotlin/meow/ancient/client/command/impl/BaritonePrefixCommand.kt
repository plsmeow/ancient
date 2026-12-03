package meow.ancient.client.command.impl

import meow.ancient.client.command.Command
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil
import meow.ancient.client.util.other.ChatUtil

object BaritonePrefixCommand : Command(
    name = "bprefix",
    description = "Change the Ancient navigation command prefix",
    syntax = "bprefix <symbol>"
) {
    override fun execute(args: Array<String>) {
        val settings = BaritoneAPI.getSettings()
        val prefix = settings.prefix
        if (args.isEmpty()) {
            ChatUtil.send("Current Ancient navigation prefix is '${prefix.value}'")
            return
        }
        val value = args.singleOrNull()
        if (value == null || !SettingsUtil.isValidRoutingPrefix(value)) {
            ChatUtil.error("The navigation prefix must be one Unicode symbol, not whitespace, a control character, or '/'.")
            return
        }
        val previous = prefix.value
        SettingsUtil.parseAndApply(settings, "prefix", value)
        if (!SettingsUtil.trySave(settings)) {
            prefix.value = previous
            ChatUtil.error("Could not save the navigation prefix; it has not changed.")
            return
        }
        ChatUtil.success("Navigation prefix changed from '$previous' to '$value'")
    }
}
