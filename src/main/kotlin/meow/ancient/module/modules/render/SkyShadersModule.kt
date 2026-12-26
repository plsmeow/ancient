package meow.ancient.module.modules.render

import meow.ancient.client.extensions.RENDER
import meow.ancient.module.Module
import meow.ancient.client.util.render.SkyShaderRenderer

object SkyShadersModule : Module(
    name = "Sky Shaders",
    category = RENDER
) {
    private val styles = SkyShaderRenderer.styles
    private val style by mode("Style", styles.first(), styles)
    val styleIndex get() = styles.indexOf(style)
    val speed by number("Speed", 1.0, 0.0, 3.0, 0.1, 1)
    val scale by number("Scale", 1.0, 0.5, 3.0, 0.1, 1)
    val brightness by number("Brightness", 1.0, 0.1, 1.5, 0.05, 2)
}
