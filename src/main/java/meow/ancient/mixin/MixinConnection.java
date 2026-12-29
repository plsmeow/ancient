package meow.ancient.mixin;

import meow.ancient.event.EventManager;
import meow.ancient.client.util.inventory.SlownessManager;
import meow.ancient.client.util.inventory.SilentSwapUtil;
import meow.ancient.client.util.action.ActionCoordinator;
import meow.ancient.network.SilentPacketQueue;
import meow.ancient.module.modules.other.PingSpoofModule;
import meow.ancient.module.modules.movement.grimnew.MovementHooks;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import meow.ancient.event.events.PacketReceiveEvent;
import meow.ancient.event.events.PacketSendEvent;
import meow.ancient.event.events.PacketSentEvent;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public class MixinConnection {
    @Shadow
    private Channel channel;
    @Unique
    private boolean ancient$sentPositionThisTick;
    @Unique
    private int lastServerSlot = -1;

    @Inject(method = "doSendPacket", at = @At("HEAD"))
    private void ancient$separatePositions(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        if (packet instanceof ServerboundClientTickEndPacket) {
            ancient$sentPositionThisTick = false;
        } else if (packet instanceof ServerboundMovePlayerPacket move && move.hasPosition()) {
            if (ancient$sentPositionThisTick) {
                channel.write(ServerboundClientTickEndPacket.INSTANCE);
            }
            ancient$sentPositionThisTick = true;
        }
    }
    @Inject(
        method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onSendPacket(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        Connection connection = (Connection) (Object) this;
        if (packet instanceof ServerboundPongPacket && MovementHooks.isAnyTransactionActive()
                && MovementHooks.holdPong(() -> connection.send(packet, listener, flush))) {
            ci.cancel();
            return;
        }
        boolean silent = SilentPacketQueue.consume(packet);
        if (!ActionCoordinator.canSendPacket(connection, packet)) {
            ci.cancel();
            return;
        }
        if (packet instanceof ServerboundSetCarriedItemPacket heldItemPacket) {
            if (!SilentSwapUtil.canSendCarriedItem(connection, heldItemPacket.getSlot(), lastServerSlot)
                    || heldItemPacket.getSlot() == lastServerSlot) {
                ci.cancel();
                return;
            }
        }
        if (packet instanceof ServerboundContainerClosePacket) {
            SlownessManager.onContainerClose((Connection) (Object) this);
        }
        if (!silent) {
            PacketSendEvent event = new PacketSendEvent(packet, connection);
            EventManager.INSTANCE.post(event);
            if (!event.getCancel() && packet instanceof ServerboundKeepAlivePacket keepAlive && channel != null) {
                PingSpoofModule.INSTANCE.onKeepAlive(event, keepAlive, channel.eventLoop());
            }
            if (event.getCancel()) {
                ci.cancel();
                return;
            }
        }
        if (!ActionCoordinator.canSendPacket(connection, packet)) {
            ci.cancel();
            return;
        }
        if (packet instanceof ServerboundSetCarriedItemPacket heldItemPacket) {
            int slot = heldItemPacket.getSlot();
            if (!SilentSwapUtil.canSendCarriedItem(connection, slot, lastServerSlot) || slot == lastServerSlot) {
                ci.cancel();
                return;
            }
            lastServerSlot = slot;
        }
        SilentSwapUtil.onPacketSending(connection, packet, lastServerSlot);
        SilentSwapUtil.onPacketSent(connection, packet, lastServerSlot);
        ActionCoordinator.onPacketSent(connection, packet);
        EventManager.INSTANCE.post(new PacketSentEvent(packet));
    }

    @Inject(
        method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onReceivePacket(ChannelHandlerContext context, Packet<?> packet, CallbackInfo ci) {
        PacketReceiveEvent event = new PacketReceiveEvent(packet);
        EventManager.INSTANCE.post(event);
        if (event.getCancel()) {
            ci.cancel();
            return;
        }
        SilentSwapUtil.onPacketReceived((Connection) (Object) this, packet);
    }

    @Inject(method = "channelInactive", at = @At("HEAD"))
    private void onChannelInactive(ChannelHandlerContext context, CallbackInfo ci) {
        lastServerSlot = -1;
        SilentSwapUtil.onConnectionClosed((Connection) (Object) this);
    }
}
