package meow.ancient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import meow.ancient.client.util.render.BodyPitchRenderState;
import meow.ancient.module.modules.render.NoRenderModule;
import meow.ancient.client.util.rotation.Rotation;
import meow.ancient.client.util.rotation.RotationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class MixinLivingEntityRenderer<T extends LivingEntity, S extends LivingEntityRenderState> {
    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
        at = @At("TAIL")
    )
    private void onExtractRenderState(T entity, S state, float partialTick, CallbackInfo ci) {
        if (NoRenderModule.INSTANCE.noInvisibility()) {
            state.isInvisible = false;
            state.isInvisibleToPlayer = false;
        }
        BodyPitchRenderState bodyPitchState = (BodyPitchRenderState) state;
        if (entity == Minecraft.getInstance().player && RotationManager.INSTANCE.isActive()) {
            boolean flying = entity.isFallFlying();
            bodyPitchState.ancient$setBodyPitch(flying ? Float.NaN : state.xRot);
            Rotation prev = RotationManager.INSTANCE.getPreviousServerRotation();
            Rotation curr = RotationManager.INSTANCE.getServerRotation();
            float yaw = Mth.rotLerp(partialTick, prev.getYaw(), curr.getYaw());
            float pitch = Mth.lerp(partialTick, prev.getPitch(), curr.getPitch());
            if (flying) state.bodyRot = yaw;
            float headYaw = Mth.wrapDegrees(yaw - state.bodyRot);
            state.yRot = state.isUpsideDown ? -headYaw : headYaw;
            state.xRot = state.isUpsideDown ? -pitch : pitch;
        } else {
            bodyPitchState.ancient$setBodyPitch(Float.NaN);
        }
    }

    @WrapOperation(
        method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;setupRotations(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V")
    )
    private void useBodyPitch(LivingEntityRenderer<?, ?, ?> renderer, S state, PoseStack poseStack,
                              float bodyYaw, float scale, Operation<Void> original) {
        float bodyPitch = ((BodyPitchRenderState) state).ancient$getBodyPitch();
        if (Float.isNaN(bodyPitch)) {
            original.call(renderer, state, poseStack, bodyYaw, scale);
            return;
        }

        float headPitch = state.xRot;
        state.xRot = bodyPitch;
        try {
            original.call(renderer, state, poseStack, bodyYaw, scale);
        } finally {
            state.xRot = headPitch;
        }
    }
}
