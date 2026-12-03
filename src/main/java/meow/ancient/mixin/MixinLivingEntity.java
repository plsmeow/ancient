package meow.ancient.mixin;

import meow.ancient.client.navigation.BaritoneIntegration;
import meow.ancient.client.navigation.baritone.api.event.events.RotationMoveEvent;
import meow.ancient.client.util.rotation.MoveFixMode;
import meow.ancient.client.util.rotation.Rotation;
import meow.ancient.client.util.rotation.RotationManager;
import net.minecraft.client.Minecraft;
import meow.ancient.module.modules.player.NoPushModule;
import meow.ancient.module.modules.render.SwingAnimationsModule;
import meow.ancient.module.modules.movement.ElytraFlyModule;
import meow.ancient.module.modules.movement.ElytraBoosterModule;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public class MixinLivingEntity {
    @Shadow
    public float yHeadRot;

    @Unique private RotationMoveEvent ancient$jumpRotation;
    @Unique private RotationMoveEvent ancient$elytraRotation;

    @Inject(method = "jumpFromGround", at = @At("HEAD"))
    private void ancient$baritoneBeforeJump(CallbackInfo ci) {
        if ((Object) this instanceof LocalPlayer player) {
            ancient$jumpRotation = BaritoneIntegration.movementRotation(player, RotationMoveEvent.Type.JUMP, player.getYRot(), player.getXRot());
        }
    }
    @Inject(method = "jumpFromGround", at = @At("RETURN"))
    private void ancient$baritoneAfterJump(CallbackInfo ci) {
        ancient$jumpRotation = null;
    }


    @Inject(method = "updateFallFlyingMovement", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getLookAngle()Lnet/minecraft/world/phys/Vec3;"))
    private void ancient$baritoneBeforeElytraMove(Vec3 velocity, CallbackInfoReturnable<Vec3> cir) {
        if ((Object) this instanceof LocalPlayer player) {
            ancient$elytraRotation = BaritoneIntegration.movementRotation(player, RotationMoveEvent.Type.MOTION_UPDATE, player.getYRot(), player.getXRot());
            if (ancient$elytraRotation != null) {
                player.setYRot(ancient$elytraRotation.getYaw());
                player.setXRot(ancient$elytraRotation.getPitch());
            }
        }
    }

    @Inject(method = "travelFallFlying", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V", shift = At.Shift.AFTER))
    private void ancient$baritoneAfterElytraMove(Vec3 input, CallbackInfo ci) {
        if (ancient$elytraRotation != null) {
            LivingEntity entity = (LivingEntity) (Object) this;
            entity.setYRot(ancient$elytraRotation.getOriginal().getYaw());
            entity.setXRot(ancient$elytraRotation.getOriginal().getPitch());
            ancient$elytraRotation = null;
        }
    }

    @Inject(method = "updateFallFlyingMovement(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
        at = @At("RETURN"), cancellable = true)
    private void ancient$elytraMotion(Vec3 velocity, CallbackInfoReturnable<Vec3> cir) {
        if ((Object) this instanceof LocalPlayer player && player == Minecraft.getInstance().player) {
            Vec3 motion = ElytraFlyModule.INSTANCE.getMotion(player);
            if (motion != null) {
                cir.setReturnValue(motion);
            } else if (ElytraBoosterModule.INSTANCE.isGrimMode()) {
                Vec3 bounded = ElytraBoosterModule.INSTANCE.getGrimMovement(player, cir.getReturnValue());
                if (bounded != null) cir.setReturnValue(bounded);
            }
        }
    }

    @Redirect(
        method = "jumpFromGround()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getYRot()F")
    )
    private float redirectJumpYaw(LivingEntity instance) {
        if (ancient$jumpRotation != null && BaritoneIntegration.overridesMovementRotation(instance)) {
            return ancient$jumpRotation.getYaw();
        }
        if (instance == Minecraft.getInstance().player && RotationManager.INSTANCE.isActive() && RotationManager.INSTANCE.getActiveMoveFix() != MoveFixMode.OFF) {
            return RotationManager.INSTANCE.getMovementYaw(instance.getYRot());
        }
        if (ancient$jumpRotation != null) return ancient$jumpRotation.getYaw();
        return instance.getYRot();
    }

    @Redirect(
        method = "tickHeadTurn(F)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getYRot()F")
    )
    private float redirectHeadTurnYaw(LivingEntity instance) {
        if (instance == Minecraft.getInstance().player && RotationManager.INSTANCE.isActive()) {
            return RotationManager.INSTANCE.getServerRotation().getYaw();
        }
        return instance.getYRot();
    }

    @Inject(
        method = "tick()V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;tickHeadTurn(F)V", shift = At.Shift.AFTER)
    )
    private void onAfterTickHeadTurn(CallbackInfo ci) {
        if ((Object) this == Minecraft.getInstance().player && RotationManager.INSTANCE.isActive()) {
            Rotation rot = RotationManager.INSTANCE.getServerRotation();
            this.yHeadRot = rot.getYaw();
        }
    }

    @Redirect(
        method = "updateFallFlyingMovement(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getXRot()F")
    )
    private float redirectFallFlyingPitch(LivingEntity instance) {
        if (ancient$elytraRotation != null && BaritoneIntegration.overridesMovementRotation(instance)) {
            return ancient$elytraRotation.getPitch();
        }
        if (instance == Minecraft.getInstance().player && RotationManager.INSTANCE.isActive() && RotationManager.INSTANCE.getActiveMoveFix() != MoveFixMode.OFF) {
            Rotation rot = RotationManager.INSTANCE.getCurrentRotation();
            if (rot != null) {
                return rot.getPitch();
            }
        }
        return instance.getXRot();
    }

    @Redirect(
        method = "updateFallFlyingMovement(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getLookAngle()Lnet/minecraft/world/phys/Vec3;")
    )
    private Vec3 redirectFallFlyingLookAngle(LivingEntity instance) {
        if (ancient$elytraRotation != null && BaritoneIntegration.overridesMovementRotation(instance)) {
            return Entity.calculateViewVector(ancient$elytraRotation.getPitch(), ancient$elytraRotation.getYaw());
        }
        if (instance == Minecraft.getInstance().player && RotationManager.INSTANCE.isActive() && RotationManager.INSTANCE.getActiveMoveFix() != MoveFixMode.OFF) {
            Rotation rot = RotationManager.INSTANCE.getCurrentRotation();
            if (rot != null) {
                return Entity.calculateViewVector(rot.getPitch(), rot.getYaw());
            }
        }
        return instance.getLookAngle();
    }


    @Inject(method = "getModifiedSwingDuration", at = @At("HEAD"), cancellable = true)
    private void onGetModifiedSwingDuration(CallbackInfoReturnable<Integer> cir) {
        if (SwingAnimationsModule.INSTANCE.isEnabled()) {
            cir.setReturnValue(SwingAnimationsModule.swingDuration());
        }
    }

    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void onPush(Entity entity, CallbackInfo ci) {
        if (NoPushModule.INSTANCE.shouldCancelEntityPush() && (Object) this == Minecraft.getInstance().player) {
            ci.cancel();
        }
    }

    @Inject(method = "doPush", at = @At("HEAD"), cancellable = true)
    private void onDoPush(Entity entity, CallbackInfo ci) {
        if (NoPushModule.INSTANCE.shouldCancelEntityPush() && ((Object) this == Minecraft.getInstance().player || entity == Minecraft.getInstance().player)) {
            ci.cancel();
        }
    }

}
