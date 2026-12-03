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

package meow.ancient.client.navigation.baritone.api.event.listener

import meow.ancient.client.navigation.baritone.api.event.events.*

interface IGameEventListener {
    fun onTick(event: TickEvent)
    fun onPostTick(event: TickEvent)
    fun onPlayerUpdate(event: PlayerUpdateEvent)
    fun onSendChatMessage(event: ChatEvent)
    fun onPreTabComplete(event: TabCompleteEvent)
    fun onChunkEvent(event: ChunkEvent)
    fun onBlockChange(event: BlockChangeEvent)
    fun onRenderPass(event: RenderEvent)
    fun onWorldEvent(event: WorldEvent)
    fun onSendPacket(event: PacketEvent)
    fun onReceivePacket(event: PacketEvent)
    fun onPlayerRotationMove(event: RotationMoveEvent)
    fun onPlayerSprintState(event: SprintStateEvent)
    fun onBlockInteract(event: BlockInteractEvent)
    fun onPlayerDeath()
    fun onPathEvent(event: PathEvent)
    fun onNavigationAction(event: NavigationActionEvent) {}
}
