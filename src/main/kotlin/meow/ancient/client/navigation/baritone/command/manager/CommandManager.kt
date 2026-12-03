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

package meow.ancient.client.navigation.baritone.command.manager

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.ICommand
import meow.ancient.client.navigation.baritone.api.command.argument.ICommandArgument
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandUnhandledException
import meow.ancient.client.navigation.baritone.api.command.exception.ICommandException
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import meow.ancient.client.navigation.baritone.api.command.manager.ICommandManager
import meow.ancient.client.navigation.baritone.api.command.registry.Registry
import meow.ancient.client.navigation.baritone.api.utils.Pair
import meow.ancient.client.navigation.baritone.command.argument.ArgConsumer
import meow.ancient.client.navigation.baritone.command.argument.CommandArguments
import meow.ancient.client.navigation.baritone.command.defaults.DefaultCommands
import java.util.Locale
import java.util.regex.Pattern
import java.util.stream.Stream

@JvmSuppressWildcards
open class CommandManager(private val baritone: Baritone) : ICommandManager {
    private val registry = Registry<ICommand>()
    init { DefaultCommands.createAll(baritone).forEach { registry.register(it) } }
    override fun getBaritone(): IBaritone = baritone
    override fun getRegistry(): Registry<ICommand> = registry
    override fun getCommand(name: String): ICommand? {
        for (command in registry.entries) if (command.getNames().contains(name.lowercase(Locale.US))) return command
        return null
    }
    override fun execute(string: String): Boolean = execute(expand(string))
    override fun execute(expanded: Pair<String, List<ICommandArgument>>): Boolean {
        val execution = from(expanded)
        execution?.execute()
        return execution != null
    }
    override fun tabComplete(expanded: Pair<String, List<ICommandArgument>>): Stream<String> = from(expanded)?.tabComplete() ?: Stream.empty()
    override fun tabComplete(prefix: String): Stream<String> {
        val pair = expand(prefix, true)
        val label = pair.first()
        val args = pair.second()
        return if (args.isEmpty()) TabCompleteHelper().addCommands(baritone.getCommandManager()).filterPrefix(label).stream() else tabComplete(pair)
    }
    private fun from(expanded: Pair<String, List<ICommandArgument>>): ExecutionWrapper? {
        val label = expanded.first()
        val args = ArgConsumer(this, expanded.second())
        val command = getCommand(label)
        return if (command == null) null else ExecutionWrapper(command, label, args)
    }
    private class ExecutionWrapper(private val command: ICommand, private val label: String, private val args: ArgConsumer) {
        fun execute() {
            try { command.execute(label, args) }
            catch (t: Throwable) {
                val exception = if (t is ICommandException) t else CommandUnhandledException(t)
                exception.handle(command, args.getArgs())
            }
        }
        fun tabComplete(): Stream<String> {
            try { return command.tabComplete(label, args) }
            catch (_: CommandException) { }
            catch (t: Throwable) { t.printStackTrace() }
            return Stream.empty()
        }
    }
    companion object {
        private fun expand(string: String, preserveEmptyLast: Boolean): Pair<String, List<ICommandArgument>> {
            val label = Pattern.compile("\\s").split(string, 2)[0]
            val args = CommandArguments.from(string.substring(label.length), preserveEmptyLast)
            return Pair(label, args)
        }
        @JvmStatic fun expand(string: String): Pair<String, List<ICommandArgument>> = expand(string, false)
    }
}
