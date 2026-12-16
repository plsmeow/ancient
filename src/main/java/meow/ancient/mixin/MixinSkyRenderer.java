package meow.ancient.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import meow.ancient.client.util.render.SkyShaderRenderer;
import meow.ancient.module.modules.render.SkyShadersModule;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
public abstract class MixinSkyRenderer {
    @Shadow @Final private RenderTarget renderTarget;

    @Inject(method = "render", at = @At(
        value = "INVOKE",
        target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderFog(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;)V",
        shift = At.Shift.AFTER
    ), cancellable = true)
    private void ancient$renderSky(GpuBufferSlice fog, SkyRenderState state, CallbackInfo ci) {
        if (state.skybox == DimensionType.Skybox.OVERWORLD && SkyShadersModule.INSTANCE.isEnabled()
            && SkyShaderRenderer.INSTANCE.render(renderTarget)) {
            ci.cancel();
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ancient$closeSky(CallbackInfo ci) {
        SkyShaderRenderer.INSTANCE.close();
    }
}
