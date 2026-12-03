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

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.IBaritoneChatControl.Companion.FORCE_COMMAND_PREFIX
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandNotFoundException
import meow.ancient.client.navigation.baritone.api.command.helpers.Paginator
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import java.util.Locale
import java.util.stream.Collectors
import java.util.stream.Stream

open class HelpCommand(baritone: IBaritone) : Command(baritone, "help", "?") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMax(1)
        if (!args.hasAny() || args.`is`(Int::class.javaObjectType)) {
            Paginator.paginate(args, Paginator(this.baritone.getCommandManager().getRegistry().descendingStream().filter { !it.hiddenFromHelp() }.collect(Collectors.toList())),
                { logDirect("All Ancient navigation commands (clickable):") }, { command ->
                    val names = java.lang.String.join("/", command.getNames())
                    val name = command.getNames()[0]
                    val shortDesc = Component.literal(" - ${command.getShortDesc()}")
                    shortDesc.setStyle(shortDesc.getStyle().withColor(ChatFormatting.DARK_GRAY))
                    val namesComponent = Component.literal(names)
                    namesComponent.setStyle(namesComponent.getStyle().withColor(ChatFormatting.WHITE))
                    val hover = Component.literal("")
                    hover.setStyle(hover.getStyle().withColor(ChatFormatting.GRAY))
                    hover.append(namesComponent)
                    hover.append("\n${command.getShortDesc()}")
                    hover.append("\n\nClick to view full help")
                    val click = String.format("%s%s %s", FORCE_COMMAND_PREFIX, label, command.getNames()[0])
                    val component = Component.literal(name)
                    component.setStyle(component.getStyle().withColor(ChatFormatting.GRAY))
                    component.append(shortDesc)
                    component.setStyle(component.getStyle().withHoverEvent(HoverEvent.ShowText(hover)).withClickEvent(ClickEvent.RunCommand(click)))
                    component
                }, FORCE_COMMAND_PREFIX + label)
        } else {
            val commandName = args.getString().lowercase(Locale.getDefault())
            val command = this.baritone.getCommandManager().getCommand(commandName) ?: throw CommandNotFoundException(commandName)
            logDirect("${java.lang.String.join(" / ", command.getNames())} - ${command.getShortDesc()}")
            logDirect("")
            command.getLongDesc().forEach { logDirect(it) }
            logDirect("")
            val returnComponent = Component.literal("Click to return to the help menu")
            returnComponent.setStyle(returnComponent.getStyle().withClickEvent(ClickEvent.RunCommand(FORCE_COMMAND_PREFIX + label)))
            logDirect(returnComponent)
        }
    }
    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = if (args.hasExactlyOne()) TabCompleteHelper().addCommands(this.baritone.getCommandManager()).filterPrefix(args.getString()).stream() else Stream.empty()
    override fun getShortDesc() = "View all commands or help on specific ones"
    override fun getLongDesc(): kotlin.collections.List<String> = listOf("Using this command, you can view detailed help information on how to use certain commands of Baritone.", "", "Usage:", "> help - Lists all commands and their short descriptions.", "> help <command> - Displays help information on a specific command.")
}
