package meow.ancient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import meow.ancient.client.util.rotation.RotationManager;
import meow.ancient.module.modules.movement.AirStuckModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public abstract class MixinAvatarRenderer {
    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At("TAIL")
    )
    private void ancient$freezePose(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        if (avatar == Minecraft.getInstance().player && AirStuckModule.INSTANCE.isEnabled()) {
            AirStuckModule.INSTANCE.freezePose(state);
        }
    }

    @WrapOperation(
        method = "extractFlightData",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Avatar;getViewVector(F)Lnet/minecraft/world/phys/Vec3;")
    )
    private Vec3 ancient$flightView(Avatar avatar, float partialTick, Operation<Vec3> original,
                                    @Local(argsOnly = true) AvatarRenderState state) {
        if (state.isFallFlying && avatar == Minecraft.getInstance().player && RotationManager.INSTANCE.isActive()) {
            return Entity.calculateViewVector(state.isUpsideDown ? -state.xRot : state.xRot, state.bodyRot);
        }
        return original.call(avatar, partialTick);
    }
}
