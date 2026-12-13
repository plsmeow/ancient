package meow.ancient.client.gui.material.components

import meow.ancient.client.gui.hud.HUD_CARD_RADIUS
import meow.ancient.client.gui.hud.hudEllipsize
import meow.ancient.client.gui.material.AnimFloat
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.other.color.Color4b
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.engine.controls.ClientRenderPipeline
import meow.ancient.client.util.render.font.Fonts
import meow.ancient.module.modules.render.ClickGuiModule
import org.joml.Matrix4f

internal const val ROW = 15f
internal const val FONT = 7f
internal val colors get() = M3Theme.current
internal val rect = ClientRenderPipeline.WINDOW_RECT
internal val popup = ClientRenderPipeline.POPUP_RECT
internal val backgroundOpacity get() = ClickGuiModule.backgroundOpacity.toFloat() / 100f

internal fun inside(mx: Double, my: Double, x: Float, y: Float, w: Float, h: Float) =
    mx >= x && mx < x + w && my >= y && my < y + h

internal fun Matrix4f.label(text: String, x: Float, centerY: Float, color: Color4b = colors.onSurface,
                           size: Float = FONT, maxWidth: Float = Float.MAX_VALUE, overlay: Boolean = false) {
    val value = if (maxWidth == Float.MAX_VALUE) text else hudEllipsize(text, maxWidth, size)
    Fonts.google_sans_medium.drawString(this, value, x, centerY - size * 0.5f - 0.4f, size, color,
        pipeline = if (overlay) ClientRenderPipeline.POPUP_TEXT else ClientRenderPipeline.WINDOW_TEXT)
}

internal fun Matrix4f.panel(x: Float, y: Float, w: Float, h: Float, overlay: Boolean = false) {
    if (overlay) {
        RenderUtils.roundedRect(this, x - 1f, y, w + 2f, h + 2f, colors.scrim.alpha(88).fade(backgroundOpacity), HUD_CARD_RADIUS, popup)
        RenderUtils.roundedRectWithBorder(this, x, y, w, h, colors.surfaceContainerLow.alpha(255).fade(backgroundOpacity),
            HUD_CARD_RADIUS, 0.6f, colors.outline.alpha(110), popup)
    } else {
        RenderUtils.hudBackground(this, x, y, w, h, colors.surfaceContainerLowest.alpha(235).fade(backgroundOpacity), HUD_CARD_RADIUS,
            0.55f, colors.outlineVariant.alpha(110), rect)
    }
}

internal fun Matrix4f.divider(x: Float, y: Float, w: Float, overlay: Boolean = false) =
    RenderUtils.rect(this, x, y, w, 0.55f, colors.outlineVariant.alpha(115), if (overlay) popup else rect)

internal fun Matrix4f.arrow(x: Float, cy: Float, open: Boolean, tint: Color4b = colors.primary,
                            progress: Float = if (open) 1f else 0f) {
    val pose = RenderUtils.currentGraphics?.pose() ?: return
    // Both rounded strokes share the same tip. The rectangle shader smooths the edges at any GUI scale.
    val direction = 1f - 2f * progress
    val angle = 0.66f * direction
    val radius = 0.49f
    val length = 2.95f
    pose.pushMatrix()
    try {
        pose.translate(x, cy + 0.9f * direction)
        pose.rotate(angle)
        RenderUtils.roundedRect(this, -length - radius, -radius, length + 2 * radius, 2 * radius, tint, radius, rect)
        pose.rotate(-2 * angle)
        RenderUtils.roundedRect(this, -radius, -radius, length + 2 * radius, 2 * radius, tint, radius, rect)
    } finally {
        pose.popMatrix()
    }
}

internal class ScrollTrack {
    private val motion = AnimFloat(speed = 18f)
    val offset get() = motion.value
    private var top = 0f
    private var height = 0f
    private var max = 0f
    private var grab: Float? = null
    private val thumb get() = (height * height / (height + max)).coerceIn(minOf(height, 12f), height)
    private val position get() = top + (height - thumb) * offset / max

    fun layout(y: Float, view: Float, content: Float) {
        top = y
        height = view
        max = (content - view).coerceAtLeast(0f)
        motion.target = motion.target.coerceIn(0f, max)
        motion.value = motion.value.coerceIn(0f, max)
    }

    fun update(dt: Float) {
        if (ClickGuiModule.animations) motion.update(motion.target, dt)
        else motion.setImmediate(motion.target)
    }

    fun render(matrix: Matrix4f, x: Float, overlay: Boolean = false) {
        if (max > 0f) RenderUtils.roundedRect(matrix, x, position, 1.7f, thumb,
            colors.primary.alpha(if (grab == null) 145 else 240), 0.8f, if (overlay) popup else rect)
    }

    fun press(y: Double): Boolean {
        if (max <= 0f) return false
        val dy = y.toFloat() - position
        grab = if (dy in 0f..thumb) dy else thumb / 2f
        drag(y)
        return true
    }

    fun drag(y: Double) {
        val start = grab ?: return
        if (height > thumb) motion.setImmediate(((y.toFloat() - top - start) / (height - thumb)).coerceIn(0f, 1f) * max)
    }

    fun release() { grab = null }
    fun reset() { release(); motion.setImmediate(0f) }
    fun move(amount: Float) {
        motion.target = (motion.target + amount).coerceIn(0f, max)
        if (!ClickGuiModule.animations) motion.setImmediate(motion.target)
    }
    fun reveal(start: Float, end: Float, immediate: Boolean = false) {
        motion.target = motion.target.coerceIn((end - height).coerceAtMost(start), start).coerceIn(0f, max)
        if (immediate || !ClickGuiModule.animations) motion.setImmediate(motion.target)
    }
}
