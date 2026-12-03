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

package meow.ancient.client.navigation.baritone.command.defaults

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.Settings
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.IBaritoneChatControl.Companion.FORCE_COMMAND_PREFIX
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeFile
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidStateException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidTypeException
import meow.ancient.client.navigation.baritone.api.command.helpers.Paginator
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import meow.ancient.client.navigation.baritone.api.utils.SettingsUtil
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import java.util.Arrays
import net.minecraft.network.chat.HoverEvent
import java.util.Locale
import java.util.stream.Collectors
import java.util.stream.Stream

open class SetCommand(baritone: IBaritone) : Command(baritone, "set", "setting", "settings") {
    override fun execute(label: String, args: IArgConsumer) {
        val arg = if (args.hasAny()) args.getString().lowercase(Locale.US) else "list"
        if (arg == "s" || arg == "save") {
            args.requireMax(0)
            if (SettingsUtil.trySave(Baritone.settings())) logDirect("Settings saved")
            return
        }
        if (arg == "load" || arg == "ld") {
            args.requireMax(1)
            val file = if (args.hasAny()) args.getString() else SettingsUtil.SETTINGS_DEFAULT_NAME
            SettingsUtil.modifiedSettings(Baritone.settings()).forEach { it.reset() }
            if (SettingsUtil.tryReadAndApply(Baritone.settings(), file)) logDirect("Settings reloaded from $file")
            return
        }
        val viewModified = arg == "m" || arg == "mod" || arg == "modified"
        val viewAll = arg == "all" || arg == "l" || arg == "list"
        if (viewModified || viewAll) {
            val search = if (args.hasAny() && args.peekAsOrNull(Int::class.javaObjectType) == null) args.getString() else ""
            args.requireMax(1)
            val toPaginate = (if (viewModified) SettingsUtil.modifiedSettings(Baritone.settings()) else Baritone.settings().allSettings)
                .stream().filter { !it.isJavaOnly() }
                .filter { it.getName().lowercase(Locale.US).contains(search.lowercase(Locale.US)) }
                .sorted { a, b -> String.CASE_INSENSITIVE_ORDER.compare(a.getName(), b.getName()) }
                .collect(Collectors.toList())
            Paginator.paginate(args, Paginator(toPaginate), {
                logDirect(if (search.isNotEmpty()) "All ${if (viewModified) "modified " else ""}settings containing the string '$search':" else "All ${if (viewModified) "modified " else ""}settings:")
            }, { setting ->
                val typeComponent = Component.literal(" (${SettingsUtil.settingTypeToString(setting)})")
                typeComponent.setStyle(typeComponent.getStyle().withColor(ChatFormatting.DARK_GRAY))
                val hoverComponent = Component.literal("")
                hoverComponent.setStyle(hoverComponent.getStyle().withColor(ChatFormatting.GRAY))
                hoverComponent.append(setting.getName())
                hoverComponent.append("\nType: ${SettingsUtil.settingTypeToString(setting)}")
                hoverComponent.append("\n\nValue:\n${SettingsUtil.settingValueToString(setting)}")
                hoverComponent.append("\n\nDefault Value:\n${SettingsUtil.settingDefaultToString(setting)}")
                val suggestion = Baritone.settings().prefix.value + "set ${setting.getName()} "
                val component = Component.literal(setting.getName())
                component.setStyle(component.getStyle().withColor(ChatFormatting.GRAY))
                component.append(typeComponent)
                component.setStyle(component.getStyle().withHoverEvent(HoverEvent.ShowText(hoverComponent)).withClickEvent(ClickEvent.SuggestCommand(suggestion)))
                component
            }, FORCE_COMMAND_PREFIX + "set $arg $search")
            return
        }
        args.requireMax(1)
        val resetting = arg.equals("reset", ignoreCase = true)
        val toggling = arg.equals("toggle", ignoreCase = true)
        val doingSomething = resetting || toggling
        if (resetting) {
            if (!args.hasAny()) {
                logDirect("Please specify 'all' as an argument to reset to confirm you'd really like to do this")
                logDirect("ALL settings will be reset. Use the 'set modified' or 'modified' commands to see what will be reset.")
                logDirect("Specify a setting name instead of 'all' to only reset one setting")
            } else if (args.peekString().equals("all", ignoreCase = true)) {
                val modified = SettingsUtil.modifiedSettings(Baritone.settings()).associateWith { it.value }
                modified.keys.forEach { it.reset() }
                if (SettingsUtil.trySave(Baritone.settings())) {
                    logDirect("All settings have been reset to their default values")
                } else {
                    @Suppress("UNCHECKED_CAST")
                    modified.forEach { (entry, value) -> (entry as Settings.Setting<Any?>).value = value }
                }
                return
            }
        }
        if (toggling) args.requireMin(1)
        val settingName = if (doingSomething) args.getString() else arg
        val setting = Baritone.settings().allSettings.stream().filter { it.getName().equals(settingName, ignoreCase = true) }.findFirst().orElse(null)
            ?: throw CommandInvalidTypeException(args.consumed(), "a valid setting")
        if (setting.isJavaOnly()) throw CommandInvalidStateException("Setting ${setting.getName()} can only be used via the api.")
        if (!doingSomething && !args.hasAny()) {
            logDirect("Value of setting ${setting.getName()}:")
            logDirect(SettingsUtil.settingValueToString(setting))
        } else {
            val oldValue = SettingsUtil.settingValueToString(setting)
            val previous = setting.value
            if (resetting) {
                setting.reset()
            } else if (toggling) {
                if (setting.getValueClass() != java.lang.Boolean::class.java) throw CommandInvalidTypeException(args.consumed(), "a toggleable setting", "some other setting")
                @Suppress("UNCHECKED_CAST")
                val boolSetting = setting as Settings.Setting<Boolean>
                boolSetting.value = !boolSetting.value
                if (!SettingsUtil.trySave(Baritone.settings())) {
                    boolSetting.value = previous as Boolean
                    return
                }
                logDirect("Toggled setting ${setting.getName()} to ${boolSetting.value}")
            } else {
                val newValue = args.getString()
                try {
                    SettingsUtil.parseAndApply(Baritone.settings(), arg, newValue)
                } catch (t: Throwable) {
                    t.printStackTrace()
                    throw CommandInvalidTypeException(args.consumed(), "a valid value", t)
                }
            }
            if (!toggling && !SettingsUtil.trySave(Baritone.settings())) {
                @Suppress("UNCHECKED_CAST")
                (setting as Settings.Setting<Any?>).value = previous
                return
            }
            if (!toggling) logDirect("Successfully ${if (resetting) "reset" else "set"} ${setting.getName()} to ${SettingsUtil.settingValueToString(setting)}")
            val oldValueComponent = Component.literal("Old value: $oldValue")
            oldValueComponent.setStyle(oldValueComponent.getStyle().withColor(ChatFormatting.GRAY).withHoverEvent(HoverEvent.ShowText(Component.literal("Click to set the setting back to this value"))).withClickEvent(ClickEvent.RunCommand(FORCE_COMMAND_PREFIX + "set ${setting.getName()} $oldValue")))
            logDirect(oldValueComponent)
            if ((setting.getName() == "chatControl" && !(setting.value as Boolean) && !Baritone.settings().chatControlAnyway.value) || (setting.getName() == "chatControlAnyway" && !(setting.value as Boolean) && !Baritone.settings().chatControl.value)) {
                logDirect("Warning: Chat commands will no longer work. If you want to revert this change, use prefix control (if enabled) or click the old value listed above.", ChatFormatting.RED)
            } else if (setting.getName() == "prefixControl" && !(setting.value as Boolean)) {
                logDirect("Warning: Prefixed commands will no longer work. If you want to revert this change, use chat control (if enabled) or click the old value listed above.", ChatFormatting.RED)
            }
        }
    }

    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> {
        if (args.hasAny()) {
            val arg = args.getString()
            if (args.hasExactlyOne() && !listOf("s", "save").contains(args.peekString().lowercase(Locale.US))) {
                if (arg.equals("reset", ignoreCase = true)) return TabCompleteHelper().addModifiedSettings().prepend("all").filterPrefix(args.getString()).stream()
                if (arg.equals("toggle", ignoreCase = true)) return TabCompleteHelper().addToggleableSettings().filterPrefix(args.getString()).stream()
                if (Arrays.asList("ld", "load").contains(arg.lowercase(Locale.US))) return RelativeFile.tabComplete(args, meow.ancient.client.config.ClientStorage.root.toPath().resolve("baritone").toFile())
                val setting = Baritone.settings().byLowerName[arg.lowercase(Locale.US)]
                if (setting != null) {
                    if (setting.getType() == java.lang.Boolean::class.java) {
                        val helper = TabCompleteHelper()
                        if (setting.value as Boolean) helper.append("true", "false") else helper.append("false", "true")
                        return helper.filterPrefix(args.getString()).stream()
                    }
                    return Stream.of(SettingsUtil.settingValueToString(setting))
                }
            } else if (!args.hasAny()) {
                return TabCompleteHelper().addSettings().sortAlphabetically().prepend("list", "modified", "reset", "toggle", "save", "load").filterPrefix(arg).stream()
            }
        }
        return Stream.empty()
    }

    override fun getShortDesc() = "View or change settings"
    override fun getLongDesc(): kotlin.collections.List<String> = listOf(
        "Using the set command, you can manage all of Baritone's settings. Almost every aspect is controlled by these settings - go wild!", "", "Usage:",
        "> set - Same as `set list`", "> set list [page] - View all settings", "> set modified [page] - View modified settings",
        "> set <setting> - View the current value of a setting", "> set <setting> <value> - Set the value of a setting",
        "> set reset all - Reset ALL SETTINGS to their defaults", "> set reset <setting> - Reset a setting to its default",
        "> set toggle <setting> - Toggle a boolean setting", "> set save - Save all settings (this is automatic tho)",
        "> set load - Load settings from settings.txt", "> set load [filename] - Load settings from another file in Ancient's baritone folder"
    )
}
