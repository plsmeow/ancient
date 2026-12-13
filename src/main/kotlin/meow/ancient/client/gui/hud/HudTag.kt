package meow.ancient.client.gui.hud

import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.other.color.Color4b
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.engine.controls.ClientRenderPipeline
import meow.ancient.client.util.render.engine.controls.MatrixControl
import meow.ancient.client.util.render.font.Fonts
import meow.ancient.module.modules.render.HudModule
import net.minecraft.client.gui.GuiGraphicsExtractor

internal class HudTag {
    companion object {
        const val HEIGHT = 14f
    }

    private var scale = 1f
    private var name = ""
    private var detail: String? = null
    private var value: String? = null
    private val fontSize get() = 8f * scale
    private val gap get() = 5f * scale
    val height get() = HEIGHT * scale
    var width = 0f
        private set

    fun layout(
        scale: Float, name: String, detail: String?, value: String?,
        maxWidth: Float = Float.POSITIVE_INFINITY
    ) {
        this.scale = scale
        this.detail = detail
        this.value = value
        val font = Fonts.google_sans_medium
        var fixed = gap * 2f
        if (detail != null) fixed += gap + font.width(detail, fontSize)
        if (value != null) fixed += gap + font.width(value, fontSize)
        val nameWidth = font.width(name, fontSize)
        if (fixed + nameWidth <= maxWidth) {
            this.name = name
            width = fixed + nameWidth
        } else {
            this.name = hudEllipsize(name, maxWidth - fixed, fontSize)
            width = fixed + font.width(this.name, fontSize)
        }
    }

    fun draw(graphics: GuiGraphicsExtractor, x: Float, y: Float, nameColor: Color4b, valueColor: Color4b) {
        val matrix = MatrixControl.matrix4fStack
        val palette = M3Theme.current
        val background = palette.surfaceContainerLowest.alpha(if (HudModule.isEnabled() && HudModule.blur) 140 else 190)
        graphics.nextStratum()
        RenderUtils.hudBackground(matrix, x, y, width, height, background, HUD_CARD_RADIUS * scale,
            0.55f * scale, palette.outlineVariant.alpha(95))
        graphics.nextStratum()
        val font = Fonts.google_sans_medium
        val textY = y + (height - fontSize) * 0.5f - 0.4f * scale
        var cursor = x + gap
        cursor += font.drawString(matrix, name, cursor, textY, fontSize, nameColor, pipeline = ClientRenderPipeline.HUD_TEXT)
        detail?.let {
            cursor += gap
            cursor += font.drawString(matrix, it, cursor, textY, fontSize, palette.tertiary, pipeline = ClientRenderPipeline.HUD_TEXT)
        }
        value?.let {
            font.drawString(matrix, it, cursor + gap, textY, fontSize, valueColor, pipeline = ClientRenderPipeline.HUD_TEXT)
        }
    }
}
