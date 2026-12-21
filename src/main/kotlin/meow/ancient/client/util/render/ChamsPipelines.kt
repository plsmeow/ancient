package meow.ancient.client.util.render

import com.mojang.blaze3d.pipeline.RenderPipeline
import com.mojang.renderpearl.api.pipeline.BindGroupLayout
import com.mojang.renderpearl.api.pipeline.BlendFunction
import com.mojang.renderpearl.api.pipeline.ColorTargetState
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology
import com.mojang.renderpearl.api.pipeline.UniformType
import net.minecraft.resources.Identifier

object ChamsPipelines {
    val COMPOSITE: RenderPipeline by lazy {
        fullscreen("chams_outline")
            .withBindGroupLayout(
                BindGroupLayout.builder()
                    .withUniform("MaskSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("ChamsConfig", UniformType.UNIFORM_BUFFER)
                    .build()
            )
            .withColorTargetState(ColorTargetState(BlendFunction.TRANSLUCENT))
            .build()
    }

    val GLOW_BLUR: RenderPipeline by lazy {
        fullscreen("chams_glow_blur")
            .withBindGroupLayout(
                BindGroupLayout.builder()
                    .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("GlowBlurConfig", UniformType.UNIFORM_BUFFER)
                    .build()
            )
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build()
    }

    val GLOW_COMPOSITE: RenderPipeline by lazy {
        fullscreen("chams_glow")
            .withBindGroupLayout(
                BindGroupLayout.builder()
                    .withUniform("MaskSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("GlowSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("ChamsConfig", UniformType.UNIFORM_BUFFER)
                    .build()
            )
            .withColorTargetState(ColorTargetState(BlendFunction.ADDITIVE))
            .build()
    }

    private fun fullscreen(name: String) = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath("ancient", "pipeline/$name"))
        .withVertexShader(Identifier.fromNamespaceAndPath("ancient", "core/kawase"))
        .withFragmentShader(Identifier.fromNamespaceAndPath("ancient", "core/$name"))
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .withCull(false)
}
