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
import meow.ancient.client.navigation.BaritoneIntegration
import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidStateException
import meow.ancient.client.navigation.baritone.api.process.IBaritoneProcess
import meow.ancient.client.navigation.baritone.api.process.PathingCommand
import meow.ancient.client.navigation.baritone.api.process.PathingCommandType
import java.util.Arrays
import java.util.stream.Stream

class ExecutionControlCommands(baritone: IBaritone) {
    @JvmField var pauseCommand: Command
    @JvmField var resumeCommand: Command
    @JvmField var pausedCommand: Command
    @JvmField var cancelCommand: Command

    init {
        val control = (baritone as Baritone).getPathingControlManager()
        baritone.getPathingControlManager().registerProcess(object : IBaritoneProcess {
            override fun isActive() = control.commandPaused
            override fun onTick(calcFailed: Boolean, isSafeToCancel: Boolean): PathingCommand {
                baritone.getInputOverrideHandler().clearAllKeys()
                return PathingCommand(null, PathingCommandType.REQUEST_PAUSE)
            }
            override fun isTemporary() = true
            override fun onLostControl() {}
            override fun priority() = IBaritoneProcess.DEFAULT_PRIORITY + 1.0
            override fun displayName0() = "Pause/Resume Commands"
        })
        pauseCommand = object : Command(baritone, "pause", "p", "paws") {
            override fun execute(label: String, args: IArgConsumer) {
                args.requireMax(0)
                if (control.commandPaused) throw CommandInvalidStateException("Already paused")
                control.commandPaused = true
                logDirect("Paused")
            }
            override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = Stream.empty()
            override fun getShortDesc() = "Pauses Baritone until you use resume"
            override fun getLongDesc(): kotlin.collections.List<String> = listOf("The pause command tells Baritone to temporarily stop whatever it's doing.", "", "This can be used to pause pathing, building, following, whatever. A single use of the resume command will start it right back up again!", "", "Usage:", "> pause")
        }
        resumeCommand = object : Command(baritone, "resume", "r", "unpause", "unpaws") {
            override fun execute(label: String, args: IArgConsumer) {
                args.requireMax(0)
                BaritoneIntegration.blockingReason()?.let { throw CommandInvalidStateException(it) }
                if (!control.commandPaused && !baritone.getBuilderProcess().isPaused()) throw CommandInvalidStateException("Not paused")
                baritone.getBuilderProcess().resume()
                control.commandPaused = false
                logDirect("Resumed")
            }
            override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = Stream.empty()
            override fun getShortDesc() = "Resumes Baritone after a pause"
            override fun getLongDesc(): kotlin.collections.List<String> = listOf("The resume command tells Baritone to resume whatever it was doing when you last used pause.", "", "Usage:", "> resume")
        }
        pausedCommand = object : Command(baritone, "paused") {
            override fun execute(label: String, args: IArgConsumer) {
                args.requireMax(0)
                logDirect("Ancient navigation is ${if (control.commandPaused || BaritoneIntegration.isPaused()) "" else "not "}paused")
            }
            override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = Stream.empty()
            override fun getShortDesc() = "Tells you if Baritone is paused"
            override fun getLongDesc(): kotlin.collections.List<String> = listOf("The paused command tells you if Baritone is currently paused by use of the pause command.", "", "Usage:", "> paused")
        }
        cancelCommand = object : Command(baritone, "cancel", "c", "stop") {
            override fun execute(label: String, args: IArgConsumer) {
                args.requireMax(0)
                control.commandPaused = false
                baritone.getPathingBehavior().cancelEverything()
                logDirect("ok canceled")
            }
            override fun tabComplete(label: String, args: IArgConsumer): Stream<String> = Stream.empty()
            override fun getShortDesc() = "Cancel what Baritone is currently doing"
            override fun getLongDesc(): kotlin.collections.List<String> = listOf("The cancel command tells Baritone to stop whatever it's currently doing.", "", "Usage:", "> cancel")
        }
    }
}
