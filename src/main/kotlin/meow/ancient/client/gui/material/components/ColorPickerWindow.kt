package meow.ancient.client.gui.material.components

import meow.ancient.client.i18n.localized
import meow.ancient.client.i18n.tr
import com.mojang.blaze3d.platform.cursor.CursorTypes
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.gui.material.ThemeManager
import meow.ancient.client.util.other.color.Color4b
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.font.Fonts
import meow.ancient.client.util.render.rect.RectCorners
import meow.ancient.client.util.render.rect.RectStyle
import meow.ancient.module.setting.ColorSetting
import net.minecraft.client.input.CharacterEvent
import org.joml.Matrix4f

class ColorPickerWindow(
    val setting: ColorSetting,
    var x: Float,
    var y: Float,
    private val surface: ColorSetting? = null
) {
    companion object {
        private const val WIDTH = 146f
        private const val SV_HEIGHT = 62f
        private val rainbow = List(7) { Color4b.ofHSB(it / 6f, 1f, 1f) }

        fun theme(right: Float, y: Float) = ColorPickerWindow(
            ColorSetting("Accent", ThemeManager.customPrimary, hasAlpha = false),
            right - WIDTH, y, ColorSetting("Surface", ThemeManager.customSurface, hasAlpha = false)
        )
    }

    private enum class Drag { NONE, SV, HUE, ALPHA }
    private var drag = Drag.NONE
    private var active = setting
    private val preset = ThemeManager.presets.firstOrNull { it.name == ThemeManager.selectedPresetName } ?: ThemeManager.MATERIAL
    var width = WIDTH
    private val padding get() = if (surface == null) 4f else 7f
    private val left get() = x + padding
    private val inner get() = width - 2f * padding
    private val svY get() = y + if (surface != null) 43f else 5f
    private val copyX get() = left + inner - 31f
    private val hueY get() = svY + SV_HEIGHT + 7f
    private val alphaY get() = hueY + 12f
    private val hexY get() = alphaY + if (setting.hasAlpha) 12f else 0f
    private val footerY get() = hexY + 21f
    val height get() = footerY - y + if (surface == null) 1f else 21f

    private var hue = 0f
    private var sat = 0f
    private var bri = 0f
    private var alpha = 1f
    private var copiedAt = 0L
    private val hex = CustomTextField(maxLength = if (setting.hasAlpha) 9 else 7,
        filterEdit = { text ->
            val raw = text.removePrefix("#")
            text.uppercase().takeIf { raw.length <= (if (setting.hasAlpha) 8 else 6) &&
                raw.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } }
        },
        onFinish = { _, _ -> sync() }
    ) { text ->
        val raw = text.removePrefix("#")
        if (raw.length == 6 || (active.hasAlpha && raw.length == 8)) {
            val a = if (raw.length == 8) raw.takeLast(2).toInt(16) else active.a
            active.set(Color4b.fromHex(raw.take(6)).alpha(a))
            sync(updateText = false)
        }
    }

    init {
        sync()
    }

    private fun sync(updateText: Boolean = true) {
        val hsb = active.getHSB()
        if (hsb[1] > 0f) hue = hsb[0]
        sat = hsb[1]
        bri = hsb[2]
        alpha = active.a / 255f
        if (updateText) hex.setText(active.toHex())
        preview()
    }

    private fun preview() {
        if (surface != null) M3Theme.preview = ThemeManager.createPalette("Custom", setting.value, surface.value)
        copiedAt = 0L
    }

    fun close() {
        drag = Drag.NONE
        hex.blur()
        if (surface != null) M3Theme.preview = null
    }

    fun render(matrix: Matrix4f, mouseX: Int, mouseY: Int, dt: Float) {
        val mx = mouseX.toDouble()
        val my = mouseY.toDouble()
        if (surface != null) {
            matrix.label(tr("Custom theme"), left, y + 9f, colors.onSurface, 7.6f, 71f, true)
            matrix.label("×", x + width - 13f, y + 9f, colors.onSurfaceVariant, 10f, overlay = true)
            matrix.divider(left, y + 17f, inner, true)
            val hover = inside(mx, my, x + 79f, y, 49f, 17f)
            matrix.label(localized("Use ${preset.name}", "↶ ${tr(preset.name)}"), x + 81f, y + 9f,
                if (hover) colors.primary else colors.onSurfaceVariant, 6.5f, 46f, true)
            tab(matrix, setting, left, mx, my)
            tab(matrix, surface, left + 68f, mx, my)
            button(matrix, tr("Cancel"), left, footerY, 64f, mx, my)
            button(matrix, tr("Apply"), left + 68f, footerY, 64f, mx, my, true)
        }

        // Separate gradients keep saturation and brightness independent across both triangles.
        val pure = Color4b.ofHSB(hue, 1f, 1f)
        val field = RectCorners.all(2.5f)
        RenderUtils.rect(matrix, left, svY, inner, SV_HEIGHT,
            RectStyle.gradient(Color4b.WHITE, pure, pure, Color4b.WHITE).copy(corners = field), popup)
        RenderUtils.rect(matrix, left, svY, inner, SV_HEIGHT,
            RectStyle.gradient(Color4b.TRANSPARENT, Color4b.TRANSPARENT, Color4b.BLACK, Color4b.BLACK).copy(corners = field), popup)
        marker(matrix, left + sat * inner, svY + (1f - bri) * SV_HEIGHT, active.value.alpha(255))
        val step = inner / 6f
        for (i in 0 until 6) {
            val a = rainbow[i]
            val b = rainbow[i + 1]
            val corners = when (i) {
                0 -> RectCorners(2.5f, 0f, 0f, 2.5f)
                5 -> RectCorners(0f, 2.5f, 2.5f, 0f)
                else -> RectCorners.ZERO
            }
            RenderUtils.rect(matrix, left + step * i, hueY, step, 5f,
                RectStyle.gradient(a, b, b, a).copy(corners = corners), popup)
        }
        marker(matrix, left + hue * inner, hueY + 2.5f, pure)
        if (setting.hasAlpha) {
            val solid = setting.value.alpha(255)
            val clear = colors.surfaceContainerHighest
            RenderUtils.rect(matrix, left, alphaY, inner, 5f,
                RectStyle.gradient(clear, solid, solid, clear).copy(corners = field), popup)
            marker(matrix, left + alpha * inner, alphaY + 2.5f, solid)
        }
        hex.setBounds(left, hexY, inner - 34f, ROW)
        hex.render(matrix, dt, popup = true)
        if (hex.contains(mx, my)) RenderUtils.currentGraphics?.requestCursor(CursorTypes.IBEAM)
        val copied = System.nanoTime() - copiedAt < 1_000_000_000L
        button(matrix, tr(if (copied) "Copied" else "Copy"), copyX, hexY, 31f, mx, my)
    }

    private fun tab(matrix: Matrix4f, target: ColorSetting, at: Float, mx: Double, my: Double) {
        val selected = target === active
        val hot = inside(mx, my, at, y + 21f, 64f, ROW)
        val bg = if (selected) colors.surfaceContainerHigh else if (hot) colors.surfaceContainer else colors.surfaceContainerLow
        RenderUtils.roundedRect(matrix, at, y + 21f, 64f, ROW, bg, 2.5f, popup)
        RenderUtils.roundedRectWithBorder(matrix, at + 5f, y + 25f, 7f, 7f, target.value.alpha(255),
            1.7f, 0.5f, colors.outline, popup)
        matrix.label(target.displayName, at + 17f, y + 28.5f,
            if (selected) colors.onSurface else colors.onSurfaceVariant.fade(0.73f), overlay = true)
    }

    private fun button(matrix: Matrix4f, title: String, at: Float, top: Float, w: Float,
                       mx: Double, my: Double, primary: Boolean = false) {
        val over = inside(mx, my, at, top, w, ROW)
        val bg = if (primary) colors.primary else colors.surfaceContainerHigh
        val fg = if (primary) colors.onPrimary else colors.onSurface
        RenderUtils.roundedRect(matrix, at, top, w, ROW, if (over) bg.interpolateTo(fg, 0.1) else bg, 2.5f, popup)
        matrix.label(title, at + (w - Fonts.google_sans_medium.width(title, 6.7f)) / 2f,
            top + ROW / 2, fg, 6.7f, overlay = true)
    }

    private fun marker(matrix: Matrix4f, px: Float, py: Float, color: Color4b) {
        RenderUtils.roundedRect(matrix, px - 3.6f, py - 3.6f, 7.2f, 7.2f, Color4b.BLACK.alpha(155), 3.6f, popup)
        RenderUtils.roundedRect(matrix, px - 3f, py - 3f, 6f, 6f, Color4b.WHITE, 3f, popup)
        RenderUtils.roundedRect(matrix, px - 2f, py - 2f, 4f, 4f, color, 2f, popup)
    }

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button != 0 || !inside(mouseX, mouseY, x, y, width, height)) return false
        if (hex.mouseClicked(mouseX, mouseY, button)) return true
        hex.blur()
        when {
            surface != null && mouseY < y + 18f && mouseX >= x + width - 18f -> return false
            mouseY < y + 18f && surface != null && mouseX >= x + 79f -> {
                setting.set(preset.primary)
                surface.set(preset.surface)
                sync()
            }
            surface != null && inside(mouseX, mouseY, left, y + 21f, inner, ROW) -> {
                active = if (mouseX < left + 66f) setting else surface
                sync()
            }
            surface != null && inside(mouseX, mouseY, left, footerY, 64f, ROW) -> return false
            surface != null && inside(mouseX, mouseY, left + 68f, footerY, 64f, ROW) -> {
                ThemeManager.applyCustom(setting.value, surface.value)
                return false
            }
            inside(mouseX, mouseY, copyX, hexY, 31f, ROW) -> {
                mc.keyboardHandler.clipboard = active.toHex()
                copiedAt = System.nanoTime()
            }
            inside(mouseX, mouseY, left - 3f, svY - 3f, inner + 6f, SV_HEIGHT + 6f) -> drag = Drag.SV
            inside(mouseX, mouseY, left - 3f, hueY - 3f, inner + 6f, 11f) -> drag = Drag.HUE
            setting.hasAlpha && inside(mouseX, mouseY, left - 3f, alphaY - 3f, inner + 6f, 11f) -> drag = Drag.ALPHA
        }
        mouseDragged(mouseX, mouseY, button)
        return true
    }

    fun mouseDragged(mouseX: Double, mouseY: Double, button: Int) {
        if (button != 0 || hex.mouseDragged(mouseX, button)) return
        val fraction = ((mouseX.toFloat() - left) / inner).coerceIn(0f, 1f)
        when (drag) {
            Drag.NONE -> return
            Drag.SV -> {
                sat = fraction
                bri = (1f - (mouseY.toFloat() - svY) / SV_HEIGHT).coerceIn(0f, 1f)
            }
            Drag.HUE -> hue = fraction
            Drag.ALPHA -> alpha = fraction
        }
        active.setHSB(hue, sat, bri, alpha)
        hex.setText(active.toHex())
        preview()
    }

    fun mouseReleased(button: Int) {
        if (button == 0) drag = Drag.NONE
        hex.mouseReleased(button)
    }

    fun keyPressed(code: Int, key: Int, modifiers: Int) = hex.keyPressed(code, key, modifiers)
    fun charTyped(event: CharacterEvent) = hex.charTyped(event)
}
