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
import meow.ancient.client.navigation.baritone.api.cache.IWaypoint
import meow.ancient.client.navigation.baritone.api.cache.IWorldData
import meow.ancient.client.navigation.baritone.api.cache.Waypoint
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.IBaritoneChatControl.Companion.FORCE_COMMAND_PREFIX
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.datatypes.ForWaypoints
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeBlockPos
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidStateException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidTypeException
import meow.ancient.client.navigation.baritone.api.command.helpers.Paginator
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import java.util.Collections
import java.util.Date
import java.util.HashMap
import java.util.HashSet
import java.util.function.BiFunction
import java.util.function.Function
import java.util.stream.Collectors
import java.util.stream.Stream

open class WaypointsCommand(baritone: IBaritone) : Command(baritone, "waypoints", "waypoint", "wp") {
    private var deletedWaypoints: MutableMap<IWorldData?, MutableList<IWaypoint>> = HashMap()

    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        val action = (if (args.hasAny()) Action.getByName(args.getString()) else Action.LIST)
            ?: throw CommandInvalidTypeException(args.consumed(), "an action")
        val toComponent = BiFunction<IWaypoint, Action, Component> { waypoint, componentAction ->
            val component = Component.literal("")
            val tagComponent = Component.literal(waypoint.getTag().name + " ")
            tagComponent.setStyle(tagComponent.getStyle().withColor(ChatFormatting.GRAY))
            val name = waypoint.getName()
            val nameComponent = Component.literal(if (name.isNotEmpty()) name else "<empty>")
            nameComponent.setStyle(nameComponent.getStyle().withColor(if (name.isNotEmpty()) ChatFormatting.GRAY else ChatFormatting.DARK_GRAY))
            val timestamp = Component.literal(" @ " + Date(waypoint.getCreationTimestamp()))
            timestamp.setStyle(timestamp.getStyle().withColor(ChatFormatting.DARK_GRAY))
            component.append(tagComponent)
            component.append(nameComponent)
            component.append(timestamp)
            component.setStyle(component.getStyle()
                .withHoverEvent(HoverEvent.ShowText(Component.literal("Click to select")))
                .withClickEvent(ClickEvent.RunCommand(String.format(
                    "%s%s %s %s @ %d",
                    FORCE_COMMAND_PREFIX,
                    label,
                    componentAction.names[0],
                    waypoint.getTag().getName(),
                    waypoint.getCreationTimestamp()
                ))))
            component
        }
        val transform = Function<IWaypoint, Component> { waypoint ->
            toComponent.apply(waypoint, if (action == Action.LIST) Action.INFO else action)
        }
        if (action == Action.LIST) {
            val tag = if (args.hasAny()) IWaypoint.Tag.getByName(args.peekString()) else null
            if (tag != null) args.get()
            val waypoints = if (tag != null) ForWaypoints.getWaypointsByTag(this.baritone, tag)
                else ForWaypoints.getWaypoints(this.baritone)
            if (waypoints.isNotEmpty()) {
                args.requireMax(1)
                Paginator.paginate(
                    args,
                    waypoints,
                    { logDirect(if (tag != null) String.format("All waypoints by tag %s:", tag.name) else "All waypoints:") },
                    transform,
                    String.format("%s%s %s%s", FORCE_COMMAND_PREFIX, label, action.names[0],
                        if (tag != null) " " + tag.getName() else "")
                )
            } else {
                args.requireMax(0)
                throw CommandInvalidStateException(if (tag != null) "No waypoints found by that tag" else "No waypoints found")
            }
        } else if (action == Action.SAVE) {
            var tag = if (args.hasAny()) IWaypoint.Tag.getByName(args.peekString()) else null
            if (tag == null) {
                tag = IWaypoint.Tag.USER
            } else {
                args.get()
            }
            val name = if (args.hasExactlyOne() || args.hasExactly(4)) args.getString() else ""
            val pos = if (args.hasAny()) args.getDatatypePost(RelativeBlockPos.INSTANCE, ctx.playerFeet()) else ctx.playerFeet()
            args.requireMax(0)
            val waypoint: IWaypoint = Waypoint(name, tag, pos)
            ForWaypoints.waypoints(this.baritone).addWaypoint(waypoint)
            val component = Component.literal("Waypoint added: ")
            component.setStyle(component.getStyle().withColor(ChatFormatting.GRAY))
            component.append(toComponent.apply(waypoint, Action.INFO))
            logDirect(component)
        } else if (action == Action.CLEAR) {
            args.requireMax(1)
            val name = args.getString()
            val tag = IWaypoint.Tag.getByName(name)
                ?: throw CommandInvalidStateException("Invalid tag, \"$name\"")
            val waypoints = ForWaypoints.getWaypointsByTag(this.baritone, tag)
            for (waypoint in waypoints) {
                ForWaypoints.waypoints(this.baritone).removeWaypoint(waypoint)
            }
            deletedWaypoints.computeIfAbsent(baritone.getWorldProvider().getCurrentWorld()) { ArrayList() }.addAll(waypoints.asList())
            val textComponent = Component.literal(String.format("Cleared %d waypoints, click to restore them", waypoints.size))
            textComponent.setStyle(textComponent.getStyle().withClickEvent(ClickEvent.RunCommand(String.format(
                "%s%s restore @ %s",
                FORCE_COMMAND_PREFIX,
                label,
                waypoints.asList().stream().map { wp -> wp.getCreationTimestamp().toString() }.collect(Collectors.joining(" "))
            ))))
            logDirect(textComponent)
        } else if (action == Action.RESTORE) {
            var waypoints: MutableList<IWaypoint> = ArrayList()
            val deletedWaypoints: MutableList<IWaypoint> = this.deletedWaypoints.getOrDefault(
                baritone.getWorldProvider().getCurrentWorld(), Collections.emptyList())
            if (args.peekString() == "@") {
                args.get()
                while (args.hasAny()) {
                    val timestamp = args.getAs(Long::class.javaObjectType)
                    for (waypoint in deletedWaypoints) {
                        if (waypoint.getCreationTimestamp() == timestamp) {
                            waypoints.add(waypoint)
                            break
                        }
                    }
                }
            } else {
                args.requireExactly(1)
                val size = deletedWaypoints.size
                val amount = Math.min(size, args.getAs(Int::class.javaObjectType))
                waypoints = ArrayList(deletedWaypoints.subList(size - amount, size))
            }
            waypoints.forEach(ForWaypoints.waypoints(this.baritone)::addWaypoint)
            deletedWaypoints.removeIf(waypoints::contains)
            logDirect(String.format("Restored %d waypoints", waypoints.size))
        } else {
            val waypoints = args.getDatatypeFor(ForWaypoints.INSTANCE)
            var waypoint: IWaypoint? = null
            if (args.hasAny() && args.peekString() == "@") {
                args.requireExactly(2)
                args.get()
                val timestamp = args.getAs(Long::class.javaObjectType)
                for (iWaypoint in waypoints) {
                    if (iWaypoint.getCreationTimestamp() == timestamp) {
                        waypoint = iWaypoint
                        break
                    }
                }
                if (waypoint == null) {
                    throw CommandInvalidStateException("Timestamp was specified but no waypoint was found")
                }
            } else {
                when (waypoints.size) {
                    0 -> throw CommandInvalidStateException("No waypoints found")
                    1 -> waypoint = waypoints[0]
                    else -> Unit
                }
            }
            if (waypoint == null) {
                args.requireMax(1)
                Paginator.paginate(
                    args,
                    waypoints,
                    { logDirect("Multiple waypoints were found:") },
                    transform,
                    String.format("%s%s %s %s", FORCE_COMMAND_PREFIX, label, action.names[0], args.consumedString())
                )
            } else {
                if (action == Action.INFO) {
                    logDirect(transform.apply(waypoint))
                    logDirect(String.format("Position: %s", waypoint.getLocation()))
                    val deleteComponent = Component.literal("Click to delete this waypoint")
                    deleteComponent.setStyle(deleteComponent.getStyle().withClickEvent(ClickEvent.RunCommand(String.format(
                        "%s%s delete %s @ %d", FORCE_COMMAND_PREFIX, label, waypoint.getTag().getName(), waypoint.getCreationTimestamp()
                    ))))
                    val goalComponent = Component.literal("Click to set goal to this waypoint")
                    goalComponent.setStyle(goalComponent.getStyle().withClickEvent(ClickEvent.RunCommand(String.format(
                        "%s%s goal %s @ %d", FORCE_COMMAND_PREFIX, label, waypoint.getTag().getName(), waypoint.getCreationTimestamp()
                    ))))
                    val recreateComponent = Component.literal("Click to show a command to recreate this waypoint")
                    recreateComponent.setStyle(recreateComponent.getStyle().withClickEvent(ClickEvent.SuggestCommand(String.format(
                        "%s%s save %s %s %s %s %s",
                        Baritone.settings().prefix.value,
                        label,
                        waypoint.getTag().getName(),
                        waypoint.getName(),
                        waypoint.getLocation().x,
                        waypoint.getLocation().y,
                        waypoint.getLocation().z
                    ))))
                    val backComponent = Component.literal("Click to return to the waypoints list")
                    backComponent.setStyle(backComponent.getStyle().withClickEvent(ClickEvent.RunCommand(String.format(
                        "%s%s list", FORCE_COMMAND_PREFIX, label
                    ))))
                    logDirect(deleteComponent)
                    logDirect(goalComponent)
                    logDirect(recreateComponent)
                    logDirect(backComponent)
                } else if (action == Action.DELETE) {
                    ForWaypoints.waypoints(this.baritone).removeWaypoint(waypoint)
                    deletedWaypoints.computeIfAbsent(baritone.getWorldProvider().getCurrentWorld()) { ArrayList() }.add(waypoint)
                    val textComponent = Component.literal("That waypoint has successfully been deleted, click to restore it")
                    textComponent.setStyle(textComponent.getStyle().withClickEvent(ClickEvent.RunCommand(String.format(
                        "%s%s restore @ %s", FORCE_COMMAND_PREFIX, label, waypoint.getCreationTimestamp()
                    ))))
                    logDirect(textComponent)
                } else if (action == Action.GOAL) {
                    val goal: Goal = GoalBlock(waypoint.getLocation())
                    baritone.getCustomGoalProcess().setGoal(goal)
                    logDirect(String.format("Goal: %s", goal))
                } else if (action == Action.GOTO) {
                    val goal: Goal = GoalBlock(waypoint.getLocation())
                    baritone.getCustomGoalProcess().setGoalAndPath(goal)
                    logDirect(String.format("Going to: %s", goal))
                }
            }
        }
    }

    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> {
        if (args.hasAny()) {
            if (args.hasExactlyOne()) {
                return TabCompleteHelper()
                    .append(*Action.getAllNames())
                    .sortAlphabetically()
                    .filterPrefix(args.getString())
                    .stream()
            } else {
                val action = Action.getByName(args.getString())
                if (args.hasExactlyOne()) {
                    if (action == Action.LIST || action == Action.SAVE || action == Action.CLEAR) {
                        return TabCompleteHelper()
                            .append(*IWaypoint.Tag.getAllNames())
                            .sortAlphabetically()
                            .filterPrefix(args.getString())
                            .stream()
                    } else if (action == Action.RESTORE) {
                        return Stream.empty()
                    } else {
                        return args.tabCompleteDatatype(ForWaypoints.INSTANCE)
                    }
                } else if (args.has(3) && action == Action.SAVE) {
                    args.get()
                    args.get()
                    return args.tabCompleteDatatype(RelativeBlockPos.INSTANCE)
                }
            }
        }
        return Stream.empty()
    }

    override fun getShortDesc(): String = "Manage waypoints"

    override fun getLongDesc(): List<String> = listOf(
        "The waypoint command allows you to manage Baritone's waypoints.",
        "",
        "Waypoints can be used to mark positions for later. Waypoints are each given a tag and an optional name.",
        "",
        "Note that the info, delete, and goal commands let you specify a waypoint by tag. If there is more than one waypoint with a certain tag, then they will let you select which waypoint you mean.",
        "",
        "Missing arguments for the save command use the USER tag, creating an unnamed waypoint and your current position as defaults.",
        "",
        "Usage:",
        "> wp [l/list] - List all waypoints.",
        "> wp <l/list> <tag> - List all waypoints by tag.",
        "> wp <s/save> - Save an unnamed USER waypoint at your current position",
        "> wp <s/save> [tag] [name] [pos] - Save a waypoint with the specified tag, name and position.",
        "> wp <i/info/show> <tag/name> - Show info on a waypoint by tag or name.",
        "> wp <d/delete> <tag/name> - Delete a waypoint by tag or name.",
        "> wp <restore> <n> - Restore the last n deleted waypoints.",
        "> wp <c/clear> <tag> - Delete all waypoints with the specified tag.",
        "> wp <g/goal> <tag/name> - Set a goal to a waypoint by tag or name.",
        "> wp <goto> <tag/name> - Set a goal to a waypoint by tag or name and start pathing."
    )

    private enum class Action(vararg names: String) {
        LIST("list", "get", "l"),
        CLEAR("clear", "c"),
        SAVE("save", "s"),
        INFO("info", "show", "i"),
        DELETE("delete", "d"),
        RESTORE("restore"),
        GOAL("goal", "g"),
        GOTO("goto");

        @JvmField val names = names

        companion object {
            @JvmStatic
            fun getByName(name: String): Action? {
                for (action in values()) {
                    for (alias in action.names) {
                        if (alias.equals(name, ignoreCase = true)) return action
                    }
                }
                return null
            }

            @JvmStatic
            fun getAllNames(): Array<String> {
                val names = HashSet<String>()
                for (action in values()) names.addAll(action.names)
                return names.toTypedArray()
            }
        }
    }
}
