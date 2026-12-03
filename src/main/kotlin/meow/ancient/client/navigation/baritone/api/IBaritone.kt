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

package meow.ancient.client.navigation.baritone.api

import meow.ancient.client.navigation.baritone.api.behavior.ILookBehavior
import meow.ancient.client.navigation.baritone.api.behavior.IPathingBehavior
import meow.ancient.client.navigation.baritone.api.cache.IWorldProvider
import meow.ancient.client.navigation.baritone.api.command.manager.ICommandManager
import meow.ancient.client.navigation.baritone.api.event.listener.IEventBus
import meow.ancient.client.navigation.baritone.api.pathing.calc.IPathingControlManager
import meow.ancient.client.navigation.baritone.api.process.*
import meow.ancient.client.navigation.baritone.api.selection.ISelectionManager
import meow.ancient.client.navigation.baritone.api.utils.IInputOverrideHandler
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext

interface IBaritone {
    fun getPathingBehavior(): IPathingBehavior
    fun getLookBehavior(): ILookBehavior
    fun getFollowProcess(): IFollowProcess
    fun getMineProcess(): IMineProcess
    fun getBuilderProcess(): IBuilderProcess
    fun getExploreProcess(): IExploreProcess
    fun getFarmProcess(): IFarmProcess
    fun getCustomGoalProcess(): ICustomGoalProcess
    fun getGetToBlockProcess(): IGetToBlockProcess
    fun getElytraProcess(): IElytraProcess
    fun getWorldProvider(): IWorldProvider
    fun getPathingControlManager(): IPathingControlManager
    fun getInputOverrideHandler(): IInputOverrideHandler
    fun getPlayerContext(): IPlayerContext
    fun getGameEventHandler(): IEventBus
    fun getSelectionManager(): ISelectionManager
    fun getCommandManager(): ICommandManager
    fun openClick()
}
