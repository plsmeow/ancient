package meow.ancient.client.gui.material.components

import meow.ancient.client.i18n.tr
import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.util.render.font.Fonts
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.other.color.Color4b
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.ScissorUtil
import meow.ancient.module.modules.render.ClickGuiModule
import org.joml.Matrix4f

/** Drawn after the enclosing window's scissor has been removed. Only the top menu receives input. */
internal class Dropdown(
    private val options: List<String>,
    private val selected: (String) -> Boolean,
    private val multiple: Boolean = false,
    private val swatch: ((String) -> Color4b?)? = null,
    private val minWidth: Float = 98f,
    private val label: (String) -> String = { tr(it) },
    private val select: (String) -> Unit
) {
    companion object {
        var active: Dropdown? = null
            private set
        fun close() { active = null }
        private const val STEP = 11.5f
    }

    private val scroll = ScrollTrack()
    private var x = 0f
    private var y = 0f
    private var width = 0f
    private var height = 0f
    private var cursor = -1
    private var start = 0L
    private var down = true

    fun open(left: Float, top: Float, w: Float, h: Float) {
        if (options.isEmpty()) return
        val screenW = mc.window.guiScaledWidth.toFloat()
        val screenH = mc.window.guiScaledHeight.toFloat()
        val contentWidth = options.maxOf { Fonts.google_sans_medium.width(label(it), 6.7f) }
        width = maxOf(minWidth, w, contentWidth + if (swatch == null) 13f else 23f).coerceAtMost(screenW - 6f)
        x = (left + w - width).coerceIn(3f, screenW - width - 3f)
        val below = screenH - top - h - 5f
        val above = top - 5f
        val desired = minOf(options.size, 14) * STEP + 6f
        down = below >= minOf(desired, 4 * STEP + 6f) || below >= above
        height = minOf(desired, if (down) below else above)
        y = if (down) top + h + 2f else top - height - 2f
        scroll.reset()
        scroll.layout(y + 3f, height - 6f, options.size * STEP)
        cursor = -1
        val index = options.indexOfFirst(selected)
        if (!multiple && index >= 0) scroll.reveal(index * STEP, (index + 1) * STEP, immediate = true)
        start = System.nanoTime()
        active = this
    }

    fun render(matrix: Matrix4f, mx: Int, my: Int, dt: Float) {
        scroll.update(dt)
        RenderUtils.currentGraphics?.nextStratum()
        val t = ((System.nanoTime() - start) / 100_000_000f).coerceIn(0f, 1f)
        val hidden = if (ClickGuiModule.animations)
            (height - STEP) * (1f - t) * (1f - t) else 0f
        val top = if (down) y else y + hidden
        val base = colors.surfaceContainerLowest.interpolateTo(colors.primary, 0.045)
        RenderUtils.roundedRectWithBorder(matrix, x, top, width, height - hidden, base.alpha(252),
            4f, 0.55f, colors.outlineVariant.alpha(120), popup)
        ScissorUtil.withScissor(x, top + 3f, width, height - hidden - 6f) {
            for ((i, name) in options.withIndex()) {
                val row = y + 3f + i * STEP - scroll.offset
                if (row + STEP <= y + 3f || row >= y + height - 3f) continue
                val on = selected(name)
                val hot = if (cursor >= 0) i == cursor else inside(mx.toDouble(), my.toDouble(), x, row, width - 5f, STEP)
                if (hot) RenderUtils.roundedRect(matrix, x + 3f, row, width - 7f, STEP, colors.stateHover, 2f, popup)
                val tint = swatch?.invoke(name)
                val cy = row + STEP / 2
                if (tint != null) RenderUtils.roundedRect(matrix, x + 7f, cy - 2.5f, 5f, 5f, tint, 1.3f, popup)
                val pad = if (tint == null) 6f else 16f
                val textColor = when {
                    on -> colors.primary.interpolateTo(colors.onSurface, 0.38)
                    hot -> colors.onSurfaceVariant
                    else -> colors.onSurfaceVariant.fade(0.65f)
                }
                matrix.label(label(name), x + pad, cy, textColor, 6.7f, width - pad - 7f, true)
            }
        }
        if (hidden == 0f) scroll.render(matrix, x + width - 3f, true)
    }

    private var value = ""
    private var previous = ""
    private var changedAt = 0L

    fun renderValue(matrix: Matrix4f, key: String, left: Float, cy: Float, available: Float, overlay: Boolean = false) {
        val text = label(key)
        if (value != text) {
            previous = value
            value = text
            changedAt = System.nanoTime()
        }
        val t = ((System.nanoTime() - changedAt) / 150_000_000f).coerceIn(0f, 1f)
        if (!ClickGuiModule.animations || previous.isEmpty() || t >= 1f) {
            matrix.label(text, left, cy, colors.primary, 6.7f, available, overlay)
            return
        }
        val remaining = (1f - t) * (1f - t)
        ScissorUtil.withScissor(left - 1f, cy - 5f, available + 2f, 10f) {
            matrix.label(previous, left, cy - 10f * (1f - remaining), colors.primary.fade(remaining), 6.7f, available, overlay)
            matrix.label(text, left, cy + 10f * remaining, colors.primary.fade(1f - remaining), 6.7f, available, overlay)
        }
    }

    private fun choose(index: Int) {
        val value = options.getOrNull(index) ?: return
        if (!multiple) close()
        select(value)
    }

    fun click(mx: Double, my: Double, button: Int) {
        if (button != 0 || !inside(mx, my, x, y, width, height)) return close()
        if (!inside(mx, my, x, y + 3f, width, height - 6f)) return
        if (mx >= x + width - 6f && scroll.press(my)) return
        cursor = -1
        choose(((my - y - 3f + scroll.offset) / STEP).toInt())
    }

    fun key(code: Int) {
        when (code) {
            InputConstants.KEY_ESCAPE -> close()
            InputConstants.KEY_UP, InputConstants.KEY_DOWN -> {
                if (cursor < 0) cursor = options.indexOfFirst(selected)
                cursor = (cursor + if (code == InputConstants.KEY_DOWN) 1 else -1).coerceIn(options.indices)
                scroll.reveal(cursor * STEP, (cursor + 1) * STEP)
            }
            InputConstants.KEY_SPACE, InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> choose(cursor)
        }
    }

    fun wheel(delta: Double) { cursor = -1; scroll.move(-delta.toFloat() * STEP * 2f) }
    fun drag(y: Double) = scroll.drag(y)
    fun release() = scroll.release()
}
