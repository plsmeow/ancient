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

package meow.ancient.mixin.baritone;

import java.util.ArrayList;
import java.util.List;
import meow.ancient.client.navigation.BaritoneIntegration;
import meow.ancient.client.navigation.baritone.Baritone;
import meow.ancient.client.navigation.baritone.api.IBaritone;
import meow.ancient.client.navigation.baritone.api.event.events.BlockChangeEvent;
import meow.ancient.client.navigation.baritone.api.event.events.ChunkEvent;
import meow.ancient.client.navigation.baritone.api.event.events.type.EventState;
import meow.ancient.client.navigation.baritone.api.utils.Pair;
import meow.ancient.client.navigation.baritone.cache.CachedChunk;
import meow.ancient.client.navigation.baritone.process.ElytraProcess;
import meow.ancient.client.command.ClientCommandRouter;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class MixinClientPacketListener {
    @Inject(method = "sendChat(Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true)
    private void baritone$handleOutgoingChat(String message, CallbackInfo ci) {
        if (ClientCommandRouter.handleOutgoingChat(message)) ci.cancel();
    }

    @Inject(method = "handleLevelChunkWithLight", at = @At("RETURN"))
    private void baritone$onChunkPopulated(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
        ChunkEvent.Type type = packet.isSkippable() ? ChunkEvent.Type.POPULATE_PARTIAL : ChunkEvent.Type.POPULATE_FULL;
        baritone$emitChunkEvent(EventState.POST, type, packet.x(), packet.z());
    }

    @Inject(method = "handleForgetLevelChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void baritone$beforeChunkUnload(ClientboundForgetLevelChunkPacket packet, CallbackInfo ci) {
        baritone$emitChunkEvent(EventState.PRE, ChunkEvent.Type.UNLOAD, packet.pos().x(), packet.pos().z());
    }

    @Inject(method = "handleForgetLevelChunk", at = @At("RETURN"))
    private void baritone$afterChunkUnload(ClientboundForgetLevelChunkPacket packet, CallbackInfo ci) {
        baritone$emitChunkEvent(EventState.POST, ChunkEvent.Type.UNLOAD, packet.pos().x(), packet.pos().z());
    }

    @Inject(method = "handleBlockUpdate", at = @At("RETURN"))
    private void baritone$onBlockUpdate(ClientboundBlockUpdatePacket packet, CallbackInfo ci) {
        IBaritone baritone = baritone$forConnection();
        if (baritone == null) return;

        BlockPos pos = packet.getPos();
        BlockState state = packet.getBlockState();
        if (Baritone.settings().repackOnAnyBlockChange.value && CachedChunk.BLOCKS_TO_KEEP_TRACK_OF.contains(state.getBlock())) {
            baritone.getGameEventHandler().onChunkEvent(new ChunkEvent(EventState.POST, ChunkEvent.Type.POPULATE_FULL, pos.getX() >> 4, pos.getZ() >> 4));
        } else if (baritone.getElytraProcess() instanceof ElytraProcess elytra && elytra.isActive()) {
            elytra.onBlockChange(new BlockChangeEvent(ChunkPos.containing(pos), List.of(new Pair<>(pos, state))));
        }
    }

    @Inject(method = "handleChunkBlocksUpdate", at = @At("RETURN"))
    private void baritone$onSectionUpdate(ClientboundSectionBlocksUpdatePacket packet, CallbackInfo ci) {
        IBaritone baritone = baritone$forConnection();
        if (baritone == null) return;

        List<Pair<BlockPos, BlockState>> changes = new ArrayList<>();
        packet.runUpdates((pos, state) -> changes.add(new Pair<>(pos.immutable(), state)));
        if (!changes.isEmpty()) {
            baritone.getGameEventHandler().onBlockChange(new BlockChangeEvent(ChunkPos.containing(changes.getFirst().first()), changes));
        }
    }

    @Inject(method = "handlePlayerCombatKill", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;shouldShowDeathScreen()Z"))
    private void baritone$onPlayerDeath(ClientboundPlayerCombatKillPacket packet, CallbackInfo ci) {
        IBaritone baritone = baritone$forConnection();
        if (baritone != null) baritone.getGameEventHandler().onPlayerDeath();
    }

    @Inject(method = "handleRespawn", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void baritone$beforeRespawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        if (baritone$forConnection() != null) BaritoneIntegration.onPlayerReset();
    }

    @Unique
    private IBaritone baritone$forConnection() {
        return BaritoneIntegration.forConnection((ClientPacketListener) (Object) this);
    }

    @Unique
    private void baritone$emitChunkEvent(EventState state, ChunkEvent.Type type, int x, int z) {
        IBaritone baritone = baritone$forConnection();
        if (baritone != null) baritone.getGameEventHandler().onChunkEvent(new ChunkEvent(state, type, x, z));
    }
}
