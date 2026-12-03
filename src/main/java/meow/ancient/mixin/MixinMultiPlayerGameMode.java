package meow.ancient.mixin;

import meow.ancient.client.navigation.BaritoneIntegration;
import meow.ancient.client.navigation.baritone.api.IBaritone;
import meow.ancient.client.navigation.baritone.api.event.events.BlockInteractEvent;
import meow.ancient.client.navigation.baritone.utils.accessor.IPlayerControllerMP;
import meow.ancient.client.util.rotation.Rotation;
import meow.ancient.client.util.rotation.RotationManager;
import meow.ancient.client.util.combat.AuraTerrainMiner;
import meow.ancient.module.modules.combat.CrystalAuraModule;
import meow.ancient.module.modules.player.PacketMineModule;
import meow.ancient.module.modules.render.FreeCameraModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public abstract class MixinMultiPlayerGameMode implements IPlayerControllerMP {
    @Shadow @Final private ClientPacketListener connection;

    @Accessor("isDestroying")
    @Override
    public abstract void setIsHittingBlock(boolean isHittingBlock);

    @Accessor("isDestroying")
    @Override
    public abstract boolean isHittingBlock();

    @Accessor("destroyBlockPos")
    @Override
    public abstract BlockPos getCurrentBlock();

    @Invoker("ensureHasSentCarriedItem")
    @Override
    public abstract void callSyncCurrentPlayItem();

    @Accessor("destroyDelay")
    @Override
    public abstract void setDestroyDelay(int destroyDelay);

    @Inject(method = "startDestroyBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z", at = @At("HEAD"), cancellable = true)
    private void ancient$startPacketMining(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (!BaritoneIntegration.isActing() && !AuraTerrainMiner.isVanillaCall() && PacketMineModule.INSTANCE.selectBlock(pos, direction)) {
            ancient$fireBlockInteraction(BaritoneIntegration.forConnection(connection), pos, BlockInteractEvent.Type.START_BREAK);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "continueDestroyBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z", at = @At("HEAD"), cancellable = true)
    private void ancient$continuePacketMining(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (!BaritoneIntegration.isActing() && !AuraTerrainMiner.isVanillaCall() && PacketMineModule.INSTANCE.continueMining(pos, direction)) cir.setReturnValue(true);
    }

    @Inject(method = "stopDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void ancient$keepTerrainMining(CallbackInfo ci) {
        if (!BaritoneIntegration.isActing() && CrystalAuraModule.INSTANCE.shouldKeepTerrainMining()) ci.cancel();
    }

    @Inject(method = "startDestroyBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;startPrediction(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/multiplayer/prediction/PredictiveAction;)V"))
    private void ancient$onStartBreak(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        ancient$fireBlockInteraction(BaritoneIntegration.forConnection(connection), pos, BlockInteractEvent.Type.START_BREAK);
    }

    @Inject(method = "useItemOn", at = @At("RETURN"))
    private void ancient$onUseBlock(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        if (cir.getReturnValue().consumesAction() && !player.isSpectator()) {
            ancient$fireBlockInteraction(BaritoneIntegration.forPlayer(player), hit.getBlockPos(), BlockInteractEvent.Type.USE);
        }
    }

    @Unique
    private static void ancient$fireBlockInteraction(IBaritone baritone, BlockPos pos, BlockInteractEvent.Type type) {
        if (baritone != null) baritone.getGameEventHandler().onBlockInteract(new BlockInteractEvent(pos.immutable(), type));
    }

    @Redirect(
        method = "lambda$useItem$0",
        at = @At(
            value = "NEW",
            target = "(Lnet/minecraft/world/InteractionHand;IFF)Lnet/minecraft/network/protocol/game/ServerboundUseItemPacket;"
        )
    )
    private ServerboundUseItemPacket ancient$useClientLook(InteractionHand hand, int sequence, float yaw, float pitch) {
        if (BaritoneIntegration.isActing()) {
            Rotation serverRotation = RotationManager.INSTANCE.getServerRotation();
            return new ServerboundUseItemPacket(hand, sequence, serverRotation.getYaw(), serverRotation.getPitch());
        }
        Player player = Minecraft.getInstance().player;
        if (FreeCameraModule.INSTANCE.isEnabled()) {
            return new ServerboundUseItemPacket(hand, sequence, FreeCameraModule.INSTANCE.getYaw(), FreeCameraModule.INSTANCE.getPitch());
        }
        if (player == null || player.getItemInHand(hand).is(Items.FIREWORK_ROCKET)) {
            return new ServerboundUseItemPacket(hand, sequence, yaw, pitch);
        }
        return new ServerboundUseItemPacket(
            hand,
            sequence,
            RotationManager.INSTANCE.getClientYaw(),
            RotationManager.INSTANCE.getClientPitch()
        );
    }
}
