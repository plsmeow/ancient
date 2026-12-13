package meow.ancient.mixin;

import meow.ancient.client.util.render.BodyPitchRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public class MixinBodyPitchRenderState implements BodyPitchRenderState {
    @Unique
    private float ancient$bodyPitch = Float.NaN;

    @Override
    public float ancient$getBodyPitch() {
        return ancient$bodyPitch;
    }

    @Override
    public void ancient$setBodyPitch(float pitch) {
        ancient$bodyPitch = pitch;
    }
}
