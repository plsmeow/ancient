package meow.ancient.client.util.render.font

import meow.ancient.client.util.render.VulkanShapePipelines
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.resources.Identifier

object VulkanFontPipelines {
    val MSDF_FONT_8: GuiPipeline = msdfPipeline("msdf_font_8", 8f)
    val MSDF_FONT_G_SANS: GuiPipeline = msdfPipeline("msdf_font_g_sans", 10f)
    val MSDF_FONT_P_SANS: GuiPipeline = msdfPipeline("msdf_font_p_sans", 32f)

    private fun msdfPipeline(name: String, distanceRange: Float): GuiPipeline =
        GuiPipeline.of {
            VulkanShapePipelines.guiBuilder(name)
                .withFragmentShader(Identifier.fromNamespaceAndPath("ancient", "core/font_msdf"))
                .withShaderDefine("MSDF_RANGE", distanceRange)
                .build()
        }

    fun getPipeline(distanceRange: Float): GuiPipeline {
        return when {
            distanceRange >= 20.0f -> MSDF_FONT_P_SANS
            distanceRange >= 9.0f -> MSDF_FONT_G_SANS
            else -> MSDF_FONT_8
        }
    }

    fun init() {
        MSDF_FONT_8.pipeline()
        MSDF_FONT_G_SANS.pipeline()
        MSDF_FONT_P_SANS.pipeline()
    }
}
