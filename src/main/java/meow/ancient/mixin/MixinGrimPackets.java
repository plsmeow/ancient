package meow.ancient.mixin;

import meow.ancient.module.modules.movement.grimnew.MovementHooks;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class MixinGrimPackets {
    @Unique
    private static final String ANCIENT_THREAD_CHECK = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V";

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = ANCIENT_THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void ancient$correction(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        if (MovementHooks.holdCorrection(packet, () -> packet.handle((ClientPacketListener) (Object) this))) ci.cancel();
    }

    @Inject(method = "handleMovePlayer", at = @At("RETURN"))
    private void ancient$afterCorrection(CallbackInfo ci) {
        MovementHooks.afterCorrection();
    }

    @Inject(method = "handleSetEntityMotion", at = @At(value = "INVOKE", target = ANCIENT_THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void ancient$velocity(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        if (MovementHooks.holdVelocity(packet.id(), () -> packet.handle((ClientPacketListener) (Object) this))) ci.cancel();
    }

    @Inject(method = "handleAddEntityMotion", at = @At(value = "INVOKE", target = ANCIENT_THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true)
    private void ancient$impulse(ClientboundAddEntityMotionPacket packet, CallbackInfo ci) {
        if (MovementHooks.holdVelocity(packet.id(), () -> packet.handle((ClientPacketListener) (Object) this))) ci.cancel();
    }

    @Inject(method = "handleRespawn", at = @At(value = "INVOKE", target = ANCIENT_THREAD_CHECK, shift = At.Shift.AFTER))
    private void ancient$respawn(CallbackInfo ci) {
        MovementHooks.beforeRespawn();
    }
}
