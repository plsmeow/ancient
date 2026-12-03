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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone. If not, see <https://www.gnu.org/licenses/>.
 */

package meow.ancient.client.navigation.baritone.command.defaults

import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import java.util.Arrays
import java.util.stream.Stream

open class PathCommand(baritone: IBaritone) : Command(baritone, "path") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        val process = baritone.getCustomGoalProcess()
        args.requireMax(0)
        if (process.getGoal() == null) { logDirect("No goal set"); return }
        meow.ancient.client.navigation.baritone.api.BaritoneAPI.getProvider().getWorldScanner().repack(ctx)
        process.path()
        logDirect("Now pathing")
    }
    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer) = Stream.empty<String>()
    override fun getShortDesc() = "Start heading towards the goal"
    override fun getLongDesc(): List<String> = Arrays.asList("The path command tells Baritone to head towards the current goal.", "", "Usage:", "> path - Start the pathing.")
}
