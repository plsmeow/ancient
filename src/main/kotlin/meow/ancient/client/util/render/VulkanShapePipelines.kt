package meow.ancient.client.util.render

import com.mojang.blaze3d.pipeline.RenderPipeline
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexFormat
import com.mojang.renderpearl.api.GpuFormat
import com.mojang.renderpearl.api.pipeline.BindGroupLayout
import com.mojang.renderpearl.api.pipeline.BlendFunction
import com.mojang.renderpearl.api.pipeline.ColorTargetState
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology
import com.mojang.renderpearl.api.pipeline.UniformType
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.renderer.BindGroupLayouts
import net.minecraft.client.renderer.pipeline.RenderPipelines
import net.minecraft.resources.Identifier

object VulkanShapePipelines {
    val RECT_SDF_FORMAT: VertexFormat by lazy {
        VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV1", GpuFormat.RG16_SINT)
            .addAttribute("UV2", GpuFormat.RG16_SINT)
            .addAttribute("UV3", GpuFormat.RG32_FLOAT)
            .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
            .build()
    }

    val BLUR_RECT_SDF_FORMAT: VertexFormat by lazy {
        VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV1", GpuFormat.RG16_SINT)
            .addAttribute("UV2", GpuFormat.RG16_SINT)
            .addAttribute("UV3", GpuFormat.RG32_FLOAT)
            .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
            .addAttribute("Normal", 4, GpuFormat.RGB8_SNORM)
            .build()
    }

    val RECT_SDF: GuiPipeline = shapePipeline("rect_sdf", RECT_SDF_FORMAT)
    val BLUR_RECT_SDF: GuiPipeline = shapePipeline("blur_rect_sdf", BLUR_RECT_SDF_FORMAT, textured = true)

    private fun shapePipeline(name: String, format: VertexFormat, textured: Boolean = false): GuiPipeline =
        GuiPipeline.of {
            val shader = Identifier.fromNamespaceAndPath("ancient", "core/$name")
            guiBuilder(name, textured)
                .withVertexShader(shader)
                .withFragmentShader(shader)
                .withVertexBinding(0, format)
                .build()
        }

    internal fun guiBuilder(name: String, textured: Boolean = true): RenderPipeline.Builder {
        val builder = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("ancient", "pipeline/$name"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withColorTargetState(ColorTargetState(BlendFunction.TRANSLUCENT))
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
        if (textured) {
            builder.withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
                .withVertexShader("core/position_tex_color")
        }
        return builder
    }

    val KAWASE_BLUR: RenderPipeline by lazy {
        RenderPipeline.builder()
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withLocation(Identifier.fromNamespaceAndPath("ancient", "pipeline/kawase_blur"))
            .withVertexShader(Identifier.fromNamespaceAndPath("ancient", "core/kawase"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("ancient", "core/kawase"))
            .withBindGroupLayout(
                BindGroupLayout.builder()
                    .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("KawaseConfig", UniformType.UNIFORM_BUFFER)
                    .build()
            )
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withCull(false)
            .build()
    }

    val PLAYER_FACE: GuiPipeline = texturedPipeline("player_face")
    val CORNER_SDF: GuiPipeline = texturedPipeline("corner_sdf")
    val M3_SHAPE_SDF: GuiPipeline = shapePipeline("m3_shape_sdf", RECT_SDF_FORMAT)

    private fun texturedPipeline(name: String): GuiPipeline =
        GuiPipeline.of {
            guiBuilder(name)
                .withFragmentShader(Identifier.fromNamespaceAndPath("ancient", "core/$name"))
                .build()
        }

    val CROSSHAIR: GuiPipeline = shapePipeline(
        "crosshair",
        VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV3", GpuFormat.RG32_FLOAT)
            .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
            .build()
    )

    fun init() {
        RECT_SDF.pipeline()
        BLUR_RECT_SDF.pipeline()
        CORNER_SDF.pipeline()
        PLAYER_FACE.pipeline()
        M3_SHAPE_SDF.pipeline()
        CROSSHAIR.pipeline()
        KAWASE_BLUR
    }
}
