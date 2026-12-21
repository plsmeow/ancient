package meow.ancient.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import meow.ancient.client.util.render.SkyShaderRenderer;
import meow.ancient.module.modules.render.SkyShadersModule;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
public abstract class MixinSkyRenderer {
    @Inject(method = "prepare", at = @At("HEAD"))
    private void ancient$prepareSky(SkyRenderState state, CallbackInfo ci) {
        if (state.skybox == DimensionType.Skybox.OVERWORLD && SkyShadersModule.INSTANCE.isEnabled()) {
            SkyShaderRenderer.INSTANCE.prepare();
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void ancient$renderSky(SkyRenderState state, RenderPass pass, Vector4f clearColor, CallbackInfo ci) {
        if (state.skybox == DimensionType.Skybox.OVERWORLD && SkyShadersModule.INSTANCE.isEnabled()) {
            SkyShaderRenderer.INSTANCE.render(pass);
            ci.cancel();
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ancient$closeSky(CallbackInfo ci) {
        SkyShaderRenderer.INSTANCE.close();
    }
}
