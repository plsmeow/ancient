package meow.ancient.mixin;

import meow.ancient.client.navigation.BaritoneIntegration;
import meow.ancient.client.navigation.baritone.api.event.events.RotationMoveEvent;
import net.minecraft.client.player.LocalPlayer;
import meow.ancient.client.util.rotation.RotationManager;
import meow.ancient.module.modules.player.FakePlayerEntity;
import meow.ancient.module.modules.render.FreeCameraModule;
import meow.ancient.module.modules.movement.NoWebModule;
import meow.ancient.module.modules.movement.EntityControlModule;
import meow.ancient.module.modules.movement.PhaseModule;
import meow.ancient.client.util.friend.FriendRepository;
import meow.ancient.module.modules.combat.HitBoxesModule;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class MixinEntity {
    @Unique private RotationMoveEvent ancient$motionRotation;

    @Inject(method = "moveRelative", at = @At("HEAD"))
    private void ancient$baritoneBeforeRelativeMove(float speed, Vec3 input, CallbackInfo ci) {
        if ((Object) this instanceof LocalPlayer player) {
            ancient$motionRotation = BaritoneIntegration.movementRotation(player, RotationMoveEvent.Type.MOTION_UPDATE, player.getYRot(), player.getXRot());
            if (ancient$motionRotation != null) {
                player.setYRot(ancient$motionRotation.getYaw());
                player.setXRot(ancient$motionRotation.getPitch());
            }
        }
    }

    @Inject(method = "moveRelative", at = @At("RETURN"))
    private void ancient$baritoneAfterRelativeMove(float speed, Vec3 input, CallbackInfo ci) {
        if (ancient$motionRotation != null) {
            Entity entity = (Entity) (Object) this;
            entity.setYRot(ancient$motionRotation.getOriginal().getYaw());
            entity.setXRot(ancient$motionRotation.getOriginal().getPitch());
            ancient$motionRotation = null;
        }
    }

    @Redirect(method = "updateSwimming", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;isUnderWater()Z"))
    private boolean ancient$baritoneStartSwimming(Entity entity) {
        return entity instanceof LocalPlayer player && BaritoneIntegration.allowSwimmingStart(player) || entity.isUnderWater();
    }

    @Inject(method = "collide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void ancient$phaseBlinkCollisions(Vec3 movement, CallbackInfoReturnable<Vec3> cir) {
        Entity entity = (Entity) (Object) this;
        Minecraft mc = Minecraft.getInstance();
        if (entity != mc.player || !PhaseModule.INSTANCE.isBlinkCollisionActive()) return;
        if (movement.y >= 0.0 || mc.options.keyShift.isDown()) {
            cir.setReturnValue(movement);
            return;
        }
        Vec3 down = new Vec3(0.0, movement.y, 0.0);
        Vec3 resolved = Entity.collideBoundingBox(entity, down, entity.getBoundingBox(), entity.level(),
            entity.level().getEntityCollisions(entity, entity.getBoundingBox().expandTowards(down)));
        cir.setReturnValue(new Vec3(movement.x, resolved.y, movement.z));
    }

    @Inject(method = "isLocalInstanceAuthoritative", at = @At("HEAD"), cancellable = true)
    private void ancient$controlRiddenEntity(CallbackInfoReturnable<Boolean> cir) {
        if (EntityControlModule.INSTANCE.controls((Entity) (Object) this)) cir.setReturnValue(true);
    }

    @Inject(method = "hurtOrSimulate", at = @At("HEAD"))
    private void onHurtOrSimulate(DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof FakePlayerEntity fakePlayer) {
            fakePlayer.applyDamage(source, damage);
        }
    }

    @Redirect(
        method = "moveRelative(FLnet/minecraft/world/phys/Vec3;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getYRot()F")
    )
    private float redirectMoveRelativeYaw(Entity instance) {
        if (ancient$motionRotation != null && BaritoneIntegration.overridesMovementRotation(instance)) {
            return ancient$motionRotation.getYaw();
        }
        if (instance == Minecraft.getInstance().player) {
            return RotationManager.INSTANCE.getMovementYaw(instance.getYRot());
        }
        return instance.getYRot();
    }

    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void onTurn(double xo, double yo, CallbackInfo ci) {
        if ((Object) this == Minecraft.getInstance().player && FreeCameraModule.INSTANCE.isEnabled()) {
            FreeCameraModule.INSTANCE.changeLookDirection(xo * 0.15, yo * 0.15);
            ci.cancel();
        }
    }

    @Inject(method = "makeStuckInBlock", at = @At("HEAD"), cancellable = true)
    private void onMakeStuckInBlock(BlockState state, Vec3 multiplier, CallbackInfo ci) {
        if ((Object) this == Minecraft.getInstance().player && NoWebModule.INSTANCE.shouldCancelSlowdown()) {
            ci.cancel();
        }
    }

    @Inject(method = "getPickRadius", at = @At("RETURN"), cancellable = true)
    private void onGetPickRadius(CallbackInfoReturnable<Float> cir) {
        if (!((Object) this instanceof Player player)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || player == mc.player) return;
        if (!FriendRepository.INSTANCE.isFriend(player) && HitBoxesModule.INSTANCE.isEnabled()) {
            cir.setReturnValue(cir.getReturnValue() + HitBoxesModule.size.getValue().floatValue());
        }
    }
}
