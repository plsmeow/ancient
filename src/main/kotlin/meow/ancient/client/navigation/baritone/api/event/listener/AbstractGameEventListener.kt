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

interface AbstractGameEventListener : IGameEventListener {
    override fun onTick(event: TickEvent) {}
    override fun onPostTick(event: TickEvent) {}
    override fun onPlayerUpdate(event: PlayerUpdateEvent) {}
    override fun onSendChatMessage(event: ChatEvent) {}
    override fun onPreTabComplete(event: TabCompleteEvent) {}
    override fun onChunkEvent(event: ChunkEvent) {}
    override fun onBlockChange(event: BlockChangeEvent) {}
    override fun onRenderPass(event: RenderEvent) {}
    override fun onWorldEvent(event: WorldEvent) {}
    override fun onSendPacket(event: PacketEvent) {}
    override fun onReceivePacket(event: PacketEvent) {}
    override fun onPlayerRotationMove(event: RotationMoveEvent) {}
    override fun onPlayerSprintState(event: SprintStateEvent) {}
    override fun onBlockInteract(event: BlockInteractEvent) {}
    override fun onPlayerDeath() {}
    override fun onPathEvent(event: PathEvent) {}
}
