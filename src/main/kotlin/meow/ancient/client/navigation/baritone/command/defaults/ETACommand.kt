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

open class ETACommand(baritone: IBaritone) : Command(baritone, "eta") {
    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        args.requireMax(0)
        val manager = baritone.getPathingControlManager()
        manager.mostRecentInControl().orElse(null) ?: throw meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidStateException("No process in control")
        val behavior = baritone.getPathingBehavior()
        val segment = behavior.ticksRemainingInSegment().orElse(Double.NaN)
        val goal = behavior.estimatedTicksToGoal().orElse(Double.NaN)
        logDirect(String.format("Next segment: %s\n        Goal: %s", formatTime(segment), formatTime(goal)))
        if (goal.isFinite() && goal >= 24192000) logDirect("Please don't do this to me.")
    }
    private fun formatTime(ticks: Double): String {
        if (!ticks.isFinite()) return "" + ticks
        for (i in UNITS.indices.reversed()) {
            val value = ticks.toInt() / TICKS_PER_UNIT[i]
            if (value >= 2) return String.format("%s %s (%.0f ticks)", value, UNITS[i], ticks)
        }
        return String.format("%.0f ticks", ticks)
    }
    override fun tabComplete(label: String, args: IArgConsumer) = Stream.empty<String>()
    override fun getShortDesc() = "View the current ETA"
    override fun getLongDesc(): List<String> = Arrays.asList("The ETA command provides information about the estimated time until the next segment.", "and the goal", "", "Be aware that the ETA to your goal is really unprecise", "", "Usage:", "> eta - View ETA, if present")
    companion object { private val UNITS = arrayOf("seconds", "minutes", "hours", "days", "weeks"); private val TICKS_PER_UNIT = intArrayOf(20, 1200, 72000, 1728000, 12096000) }
}
