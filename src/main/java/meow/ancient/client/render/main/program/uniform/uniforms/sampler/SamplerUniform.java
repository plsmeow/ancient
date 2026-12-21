package meow.ancient.client.render.main.program.uniform.uniforms.sampler;

import com.mojang.renderpearl.backend.opengl.GlTextureView;
import meow.ancient.client.render.texture.GlTex;
import meow.ancient.client.render.main.program.GlProgram;
import meow.ancient.client.render.main.program.uniform.GlUniform;

public class SamplerUniform extends GlUniform {
    public final int samplerId;
    
    private int currentTexId = -1;
    private GlTex currentGlTex;
    private GlTextureView currentTextureView;
    private Runnable customRunnable;
    private int uploadMode = 0;

    public SamplerUniform(String name, int location, GlProgram glProgram) {
        super(name, location, glProgram);

        samplerId = glProgram.samplersAmount + 1;
        glProgram.samplersAmount = samplerId;
    }

    public void set(GlTex texture) {
        this.currentGlTex = texture;
        this.uploadMode = 1;
        this.program.addUpdatedUniform(this);
    }

    public void set(GlTextureView textureView) {
        this.currentTextureView = textureView;
        this.uploadMode = 2;
        this.program.addUpdatedUniform(this);
    }

    public void set(int textureId) {
        this.currentTexId = textureId;
        this.uploadMode = 3;
        this.program.addUpdatedUniform(this);
    }

    public <T> void set(SamplerUniformUploader<T> applier, T texture) {
        this.customRunnable = () -> applier.uploadConsumer().accept(this, texture);
        this.uploadMode = 4;
        this.program.addUpdatedUniform(this);
    }

    @Override
    public void upload() {
        switch (this.uploadMode) {
            case 1 -> {
                if (this.currentGlTex != null)
                    SamplerUniformUploader.GL_TEX.uploadConsumer().accept(this, this.currentGlTex);
            }
            case 2 -> {
                if (this.currentTextureView != null)
                    SamplerUniformUploader.GL_TEXTURE_VIEW.uploadConsumer().accept(this, this.currentTextureView);
            }
            case 3 -> {
                SamplerUniformUploader.TEXTURE_ID.uploadConsumer().accept(this, this.currentTexId);
            }
            case 4 -> {
                if (this.customRunnable != null)
                    this.customRunnable.run();
            }
        }
    }
}
