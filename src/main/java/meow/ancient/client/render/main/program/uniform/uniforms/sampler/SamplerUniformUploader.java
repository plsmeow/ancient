package meow.ancient.client.render.main.program.uniform.uniforms.sampler;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.opengl.GlTextureView;
import meow.ancient.client.render.texture.GlTex;
import com.mojang.renderpearl.backend.opengl.GlConst;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import meow.ancient.client.render.main.FrameBufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;

import java.util.function.BiConsumer;

public record SamplerUniformUploader<T>(BiConsumer<SamplerUniform, T> uploadConsumer) {
    public static final SamplerUniformUploader<GlTex> GL_TEX = new SamplerUniformUploader<>(
            (samplerUniform, glTex) -> {
                GlStateManager state = activate(samplerUniform);
                state._bindTexture(glTex.getTexId());
            }
    );

    public static final SamplerUniformUploader<GlTextureView> GL_TEXTURE_VIEW = new SamplerUniformUploader<>(
            (samplerUniform, glTextureView) -> {
                GlStateManager state = activate(samplerUniform);
                GpuTexture texture = glTextureView.texture();
                int target;
                if ((texture.usage() & GpuTexture.USAGE_CUBEMAP_COMPATIBLE) != 0) {
                    target = GL13.GL_TEXTURE_CUBE_MAP;
                    GL11.glBindTexture(target, glTextureView.glId());
                } else {
                    target = GlConst.GL_TEXTURE_2D;
                    state._bindTexture(glTextureView.glId());
                }

                GL11.glTexParameteri(target, GL12.GL_TEXTURE_BASE_LEVEL, glTextureView.baseMipLevel());
                GL11.glTexParameteri(target, GL12.GL_TEXTURE_MAX_LEVEL, glTextureView.baseMipLevel() + glTextureView.mipLevels() - 1);
            }
    );

    public static final SamplerUniformUploader<Integer> TEXTURE_ID = new SamplerUniformUploader<>(
            (samplerUniform, id) -> {
                GlStateManager state = activate(samplerUniform);
                state._bindTexture(id);
            }
    );

    private static GlStateManager activate(SamplerUniform samplerUniform) {
        GlStateManager state = FrameBufferUtils.glState();
        state._activeTexture(GlConst.GL_TEXTURE0 + samplerUniform.samplerId);
        return state;
    }
}
