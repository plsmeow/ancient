package meow.ancient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import meow.ancient.module.modules.player.MultiActionsModule;
import meow.ancient.module.modules.movement.grimnew.MovementHooks;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.Slice;
import meow.ancient.event.EventManager;
import meow.ancient.event.events.ClientDisconnectEvent;
import meow.ancient.module.modules.player.AirPlaceModule;
import meow.ancient.module.modules.render.HideModule;
import meow.ancient.module.modules.render.FreeCameraModule;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class MixinMinecraft {
    @Invoker("startAttack")
    public abstract boolean ancient$startAttack();

    @Invoker("startUseItem")
    public abstract void ancient$startUseItem();

    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void ancient$grimKeybinds(CallbackInfo ci) {
        MovementHooks.beforeKeybinds(Minecraft.getInstance().player, this::ancient$startAttack, this::ancient$startUseItem);
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void ancient$grimAttack(CallbackInfoReturnable<Boolean> cir) {
        if (MovementHooks.holdAttack()) cir.setReturnValue(false);
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void ancient$grimUse(CallbackInfo ci) {
        if (MovementHooks.holdUse()) ci.cancel();
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void ancient$grimContinueAttack(boolean attacking, CallbackInfo ci) {
        if (MovementHooks.suppressContinueAttack()) ci.cancel();
    }

    @ModifyExpressionValue(method = "handleKeybinds",
        slice = @Slice(from = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;releaseUsingItem(Lnet/minecraft/world/entity/player/Player;)V")),
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z", ordinal = 0))
    private boolean ancient$manualAttackWhileUsing(boolean clicked) {
        if (clicked && MultiActionsModule.INSTANCE.allowClick()) ancient$startAttack();
        return clicked;
    }

    @ModifyExpressionValue(
        method = "startUseItem",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/HitResult;getType()Lnet/minecraft/world/phys/HitResult$Type;")
    )
    private HitResult.Type ancient$airPlaceOnMiss(HitResult.Type type) {
        return AirPlaceModule.INSTANCE.shouldConvertMiss(type) ? HitResult.Type.BLOCK : type;
    }

    @ModifyExpressionValue(method = "continueAttack", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z"))
    private boolean ancient$manualMiningWhileUsing(boolean using, boolean held) {
        return using && !MultiActionsModule.INSTANCE.allowMining(held);
    }

    @ModifyExpressionValue(method = "startUseItem", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;isDestroying()Z"))
    private boolean ancient$manualUseWhileMining(boolean mining) {
        return mining && !MultiActionsModule.INSTANCE.allowUse();
    }

    @Redirect(method = "pick(F)V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/player/LocalPlayer;raycastHitResult(FLnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/HitResult;"))
    private HitResult ancient$pickFromFreeCamera(LocalPlayer player, float partialTicks, Entity cameraEntity) {
        if (FreeCameraModule.INSTANCE.isEnabled()) return FreeCameraModule.INSTANCE.pick(partialTicks);
        return player.raycastHitResult(partialTicks, cameraEntity);
    }

    @Redirect(method = "startUseItem", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/player/LocalPlayer;isWithinEntityInteractionRange(Lnet/minecraft/world/entity/Entity;D)Z"))
    private boolean ancient$useEntityFromFreeCamera(LocalPlayer player, Entity entity, double padding) {
        if (!FreeCameraModule.INSTANCE.isEnabled()) return player.isWithinEntityInteractionRange(entity, padding);
        double reach = player.entityInteractionRange() + padding;
        return !entity.isRemoved() && entity.getBoundingBox().distanceToSqr(Minecraft.getInstance().gameRenderer.mainCamera().position()) < reach * reach;
    }

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("HEAD"))
    private void onDisconnect(Screen screen, boolean transferring, boolean keepResourcePacks, CallbackInfo ci) {
        MovementHooks.beforeRespawn();
        EventManager.INSTANCE.post(ClientDisconnectEvent.INSTANCE);
    }

    @Inject(method = "clearClientLevel(Lnet/minecraft/client/gui/screens/Screen;)V", at = @At("HEAD"))
    private void onClearClientLevel(Screen screen, CallbackInfo ci) {
        MovementHooks.beforeRespawn();
        EventManager.INSTANCE.post(ClientDisconnectEvent.INSTANCE);
    }

    @Inject(method = "createTitle", at = @At("HEAD"), cancellable = true)
    private void ancient$getWindowTitle(CallbackInfoReturnable<String> cir) {
        if (HideModule.isActive) return;
        cir.setReturnValue("Ancient");
    }
}
