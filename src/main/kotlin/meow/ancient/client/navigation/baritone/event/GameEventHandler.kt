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

package meow.ancient.client.navigation.baritone.event

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.event.events.*
import meow.ancient.client.navigation.baritone.api.event.events.type.EventState
import meow.ancient.client.navigation.baritone.api.event.listener.IEventBus
import meow.ancient.client.navigation.baritone.api.event.listener.IGameEventListener
import meow.ancient.client.navigation.baritone.api.utils.Helper
import meow.ancient.client.navigation.baritone.cache.CachedChunk
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import java.util.concurrent.CopyOnWriteArrayList

class GameEventHandler(private val baritone: Baritone) : IEventBus, Helper {
    private val listeners = CopyOnWriteArrayList<IGameEventListener>()
    override fun onTick(event: TickEvent) {
        if (event.getType() == TickEvent.Type.IN) {
            try {
                baritone.bsi = BlockStateInterface(baritone.getPlayerContext(), true)
            } catch (ex: Exception) {
                ex.printStackTrace()
                baritone.bsi = null
            }
        } else {
            baritone.bsi = null
        }
        listeners.forEach { it.onTick(event) }
    }
    override fun onPostTick(event: TickEvent) {
        listeners.forEach { it.onPostTick(event) }
    }
    override fun onPlayerUpdate(event: PlayerUpdateEvent) {
        listeners.forEach { it.onPlayerUpdate(event) }
    }
    override fun onSendChatMessage(event: ChatEvent) {
        listeners.forEach { it.onSendChatMessage(event) }
    }
    override fun onPreTabComplete(event: TabCompleteEvent) {
        listeners.forEach { it.onPreTabComplete(event) }
    }
    override fun onChunkEvent(event: ChunkEvent) {
        val state = event.getState()
        val type = event.getType()
        val world = baritone.getPlayerContext().world()
        val isPreUnload = state == EventState.PRE && type == ChunkEvent.Type.UNLOAD &&
            world.getChunkSource().getChunk(event.getX(), event.getZ(), false) != null
        if (event.isPostPopulate() || isPreUnload) {
            baritone.getWorldProvider().ifWorldLoaded { worldData ->
                val chunk = world.getChunk(event.getX(), event.getZ())
                worldData.getCachedWorld().queueForPacking(chunk)
            }
        }
        listeners.forEach { it.onChunkEvent(event) }
    }
    override fun onBlockChange(event: BlockChangeEvent) {
        if (Baritone.settings().repackOnAnyBlockChange.value) {
            val keepingTrackOf = event.getBlocks().stream().map { it.second() }.map { it.block }
                .anyMatch { CachedChunk.BLOCKS_TO_KEEP_TRACK_OF.contains(it) }
            if (keepingTrackOf) {
                baritone.getWorldProvider().ifWorldLoaded { worldData ->
                    val world = baritone.getPlayerContext().world()
                    val pos = event.getChunkPos()
                    worldData.getCachedWorld().queueForPacking(world.getChunk(pos.x(), pos.z()))
                }
            }
        }
        listeners.forEach { it.onBlockChange(event) }
    }
    override fun onRenderPass(event: RenderEvent) {
        listeners.forEach { it.onRenderPass(event) }
    }
    override fun onWorldEvent(event: WorldEvent) {
        val cache = baritone.getWorldProvider()
        if (event.getState() == EventState.POST) {
            cache.closeWorld()
            val world = event.getWorld()
            if (world != null) cache.initWorld(world)
        }
        listeners.forEach { it.onWorldEvent(event) }
    }
    override fun onSendPacket(event: PacketEvent) {
        listeners.forEach { it.onSendPacket(event) }
    }
    override fun onReceivePacket(event: PacketEvent) {
        listeners.forEach { it.onReceivePacket(event) }
    }
    override fun onPlayerRotationMove(event: RotationMoveEvent) {
        listeners.forEach { it.onPlayerRotationMove(event) }
    }
    override fun onPlayerSprintState(event: SprintStateEvent) {
        listeners.forEach { it.onPlayerSprintState(event) }
    }
    override fun onBlockInteract(event: BlockInteractEvent) {
        listeners.forEach { it.onBlockInteract(event) }
    }
    override fun onPlayerDeath() {
        listeners.forEach { it.onPlayerDeath() }
    }
    override fun onPathEvent(event: PathEvent) {
        listeners.forEach { it.onPathEvent(event) }
    }
    override fun onNavigationAction(event: NavigationActionEvent) {
        listeners.forEach { it.onNavigationAction(event) }
    }
    override fun registerEventListener(listener: IGameEventListener) {
        listeners.add(listener)
    }
}
