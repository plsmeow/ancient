package meow.ancient.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import meow.ancient.module.modules.movement.grimnew.MovementHooks;
import org.spongepowered.asm.mixin.Shadow;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import meow.ancient.client.gui.material.ClickGuiScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import meow.ancient.client.util.rotation.RotationManager;
import meow.ancient.client.util.action.ActionCoordinator;
import meow.ancient.client.util.inventory.SilentSwapUtil;
import meow.ancient.event.EventManager;
import meow.ancient.event.events.PlayerTickEndEvent;
import meow.ancient.event.events.PlayerUpdateEvent;
import meow.ancient.event.events.PlayerPreMovementEvent;
import meow.ancient.event.events.PlayerMovementSentEvent;
import meow.ancient.module.modules.combat.HitAuraModule;
import meow.ancient.module.modules.combat.VelocityModule;
import meow.ancient.module.modules.combat.SpearKillModule;
import meow.ancient.module.modules.combat.TriggerBotModule;
import meow.ancient.module.modules.movement.InventoryMoveModule;
import meow.ancient.module.modules.movement.ElytraRecastModule;
import meow.ancient.module.modules.movement.FlyTargetModule;
import meow.ancient.module.modules.movement.PhaseModule;
import meow.ancient.module.modules.movement.NoSlowModule;
import meow.ancient.module.modules.movement.ScaffoldModule;
import net.minecraft.client.player.LocalPlayer;
import meow.ancient.module.modules.player.NoPushModule;
import meow.ancient.module.modules.player.PacketMineModule;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(LocalPlayer.class)
public abstract class MixinLocalPlayer {
    @Shadow protected abstract boolean isSprintingPossible(boolean flying);

    @Inject(method = "sendPosition", at = @At("HEAD"), cancellable = true)
    private void ancient$grimPosition(CallbackInfo ci) {
        if (MovementHooks.replacePositionPacket((LocalPlayer) (Object) this)) ci.cancel();
    }

    @Inject(method = "aiStep", at = @At("HEAD"))
    private void ancient$grimJump(CallbackInfo ci) {
        MovementHooks.beforeAiStep((LocalPlayer) (Object) this);
    }

    @ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;canStartSprinting()Z"))
    private boolean ancient$grimSprint(boolean vanilla) {
        if (!MovementHooks.isAnyDriverProcessing()) return vanilla;
        LocalPlayer player = (LocalPlayer) (Object) this;
        return MovementHooks.canStartSprinting(player, vanilla, () -> isSprintingPossible(player.getAbilities().flying));
    }

    @ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Input;sprint()Z"))
    private boolean ancient$grimSprintInput(boolean vanilla) {
        return MovementHooks.sprintInput((LocalPlayer) (Object) this, vanilla);
    }
    @Inject(method = "clientSideCloseContainer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"), cancellable = true)
    private void ancient$closeUnderlyingContainer(CallbackInfo ci) {
        if (Minecraft.getInstance().gui.screen() != ClickGuiScreen.INSTANCE) return;
        if (ClickGuiScreen.parentScreen instanceof MenuAccess<?>) ClickGuiScreen.INSTANCE.replaceParent(null);
        ci.cancel();
    }

    @Inject(method = "aiStep()V", at = @At("RETURN"))
    private void ancient$recastElytra(CallbackInfo ci) {
        ElytraRecastModule.INSTANCE.onAfterMovement((LocalPlayer) (Object) this);
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void onTick(CallbackInfo ci) {
        ActionCoordinator.INSTANCE.beginTick();
        SilentSwapUtil.INSTANCE.onTickStart();
        RotationManager.INSTANCE.onPreUpdate();
        EventManager.INSTANCE.post(PlayerUpdateEvent.INSTANCE);
        HitAuraModule.INSTANCE.onRotationTick();
        RotationManager.INSTANCE.onPostUpdate();
        InventoryMoveModule.INSTANCE.applySlownessInput(((LocalPlayer) (Object) this).input);
        if (VelocityModule.INSTANCE.shouldFreezeTick()) ci.cancel();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void onTickEnd(CallbackInfo ci) {
        EventManager.INSTANCE.post(PlayerTickEndEvent.INSTANCE);
    }

    @Inject(method = "sendChanges", at = @At("HEAD"))
    private void onPreSendChanges(CallbackInfo ci) {
        RotationManager.INSTANCE.onPreSendChanges((LocalPlayer) (Object) this);
        LocalPlayer player = (LocalPlayer) (Object) this;
        if (player == net.minecraft.client.Minecraft.getInstance().player && player.connection.hasClientLoaded()) {
            InventoryMoveModule.INSTANCE.processBeforeMovement();
            PacketMineModule.INSTANCE.flushAborts();
            EventManager.INSTANCE.post(PlayerPreMovementEvent.INSTANCE);
        }
    }

    @Inject(method = "sendChanges", at = @At("RETURN"))
    private void onPostSendChanges(CallbackInfo ci) {
        RotationManager.INSTANCE.onPostSendChanges((LocalPlayer) (Object) this);
        LocalPlayer player = (LocalPlayer) (Object) this;
        if (player == net.minecraft.client.Minecraft.getInstance().player && player.connection.hasClientLoaded()) {
            InventoryMoveModule.INSTANCE.onMovementSent();
            EventManager.INSTANCE.post(PlayerMovementSentEvent.INSTANCE);
        }
    }

    @Inject(method = "canStartSprinting", at = @At("HEAD"), cancellable = true)
    private void preventSprintBeforeCriticalMovement(CallbackInfoReturnable<Boolean> cir) {
        if (HitAuraModule.INSTANCE.shouldPreventSprint() || TriggerBotModule.INSTANCE.shouldPreventSprint()
            || InventoryMoveModule.INSTANCE.shouldPreventSprint()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isSlowDueToUsingItem", at = @At("HEAD"), cancellable = true)
    private void onIsSlowDueToUsingItem(CallbackInfoReturnable<Boolean> cir) {
        if (NoSlowModule.INSTANCE.shouldCancelSlowdown()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "itemUseSpeedMultiplier", at = @At("HEAD"), cancellable = true)
    private void onItemUseSpeedMultiplier(CallbackInfoReturnable<Float> cir) {
        if (NoSlowModule.INSTANCE.shouldCancelSlowdown()) {
            cir.setReturnValue(1.0f);
        }
    }

    @WrapMethod(method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V")
    private void onMove(MoverType type, Vec3 movement, Operation<Void> original) {
        if (MovementHooks.suppressMove((LocalPlayer) (Object) this)) return;
        if (type != MoverType.SELF) {
            original.call(type, movement);
            return;
        }

        LocalPlayer player = (LocalPlayer) (Object) this;
        Vec3 phase = PhaseModule.INSTANCE.getVanillaMotion(player);
        if (phase != null) {
            boolean noPhysics = player.noPhysics;
            player.noPhysics = true;
            try {
                player.setDeltaMovement(Vec3.ZERO);
                original.call(type, phase);
            } finally {
                player.noPhysics = noPhysics;
            }
            return;
        }

        if (SpearKillModule.INSTANCE.shouldOverrideMovement()) {
            Vec3 motion = SpearKillModule.INSTANCE.getMotion();
            if (motion != null) {
                player.setDeltaMovement(motion);
                original.call(type, motion);
                return;
            }
        }

        Vec3 flight = FlyTargetModule.INSTANCE.getMotion(player);
        if (flight != null) {
            player.setDeltaMovement(flight);
            original.call(type, flight);
            return;
        }
        original.call(type, ScaffoldModule.INSTANCE.limitMovement(movement));
    }

    @Inject(method = "moveTowardsClosestSpace", at = @At("HEAD"), cancellable = true)
    private void onMoveTowardsClosestSpace(double x, double z, CallbackInfo ci) {
        if (NoPushModule.INSTANCE.shouldCancelBlockPush() || PhaseModule.INSTANCE.shouldCancelBlockPush()) {
            ci.cancel();
        }
    }
}
