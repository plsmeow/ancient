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
import meow.ancient.client.navigation.baritone.api.command.ICommand
import java.util.ArrayList
import java.util.Arrays
import java.util.Collections
import java.util.Objects

class DefaultCommands private constructor() {
    companion object {
        @JvmStatic fun createAll(baritone: IBaritone): kotlin.collections.List<ICommand> {
            Objects.requireNonNull(baritone)
            val commands = ArrayList<ICommand>(Arrays.asList(
                HelpCommand(baritone),
                SetCommand(baritone),
                CommandAlias(baritone, Arrays.asList("modified", "mod", "baritone", "modifiedsettings"), "List modified settings", "set modified"),
                CommandAlias(baritone, "reset", "Reset all settings or just one", "set reset"),
                GoalCommand(baritone),
                GotoCommand.create(baritone),
                FlyCommand(baritone),
                PathCommand(baritone),
                ProcCommand(baritone),
                ETACommand(baritone),
                VersionCommand(baritone),
                RepackCommand(baritone),
                BuildCommand(baritone),
                //new SchematicaCommand(baritone),
                LitematicaCommand(baritone),
                ComeCommand(baritone),
                AxisCommand(baritone),
                ForceCancelCommand(baritone),
                GcCommand(baritone),
                InvertCommand(baritone),
                TunnelCommand(baritone),
                RenderCommand(baritone),
                FarmCommand(baritone),
                FollowCommand(baritone),
                PickupCommand(baritone),
                ExploreFilterCommand(baritone),
                ReloadAllCommand(baritone),
                SaveAllCommand(baritone),
                ExploreCommand(baritone),
                BlacklistCommand(baritone),
                FindCommand(baritone),
                MineCommand(baritone),
                ClickCommand(baritone),
                SurfaceCommand.create(baritone),
                ThisWayCommand(baritone),
                WaypointsCommand(baritone),
                CommandAlias(baritone, "sethome", "Sets your home waypoint", "waypoints save home"),
                CommandAlias(baritone, "home", "Path to your home waypoint", "waypoints goto home"),
                SelCommand(baritone),
                ElytraCommand(baritone)
            ))
            val prc = ExecutionControlCommands(baritone)
            commands.add(prc.pauseCommand)
            commands.add(prc.resumeCommand)
            commands.add(prc.pausedCommand)
            commands.add(prc.cancelCommand)
            return Collections.unmodifiableList(commands)
        }
    }
}
