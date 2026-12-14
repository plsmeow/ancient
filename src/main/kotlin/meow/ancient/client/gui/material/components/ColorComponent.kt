package meow.ancient.client.gui.material.components

import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.ScissorUtil
import meow.ancient.module.modules.render.ClickGuiModule
import meow.ancient.module.setting.ColorSetting
import net.minecraft.client.input.CharacterEvent
import org.joml.Matrix4f

class ColorComponent(private val colorSetting: ColorSetting) : SettingComponent(colorSetting) {
    private var picker: ColorPickerWindow? = null
    private var expanded = false
    private var expansion = 0f
    private val progress get() = expansion * expansion * (3f - 2f * expansion)
    internal val measuredHeight get() = ROW + (picker?.height ?: 0f) * progress

    internal fun animate(dt: Float) {
        if (picker == null) return
        expansion = if (ClickGuiModule.animations) {
            (expansion + (if (expanded) dt else -dt) / 0.19f).coerceIn(0f, 1f)
        } else if (expanded) 1f else 0f
        if (!expanded && expansion == 0f) picker = null
    }

    override fun render(matrix: Matrix4f, x: Float, y: Float, width: Float, mouseX: Int, mouseY: Int, dt: Float): Float {
        this.x = x
        this.y = y
        this.width = width
        height = measuredHeight
        matrix.label(setting.displayName, x + 2f, y + ROW / 2, maxWidth = width - 36f)
        RenderUtils.roundedRectWithBorder(matrix, x + width - 31f, y + 3f, 17f, 9f, colorSetting.value,
            2f, 0.6f, colors.outline, rect)
        matrix.arrow(x + width - 7f, y + ROW / 2, expanded, progress = progress)
        val editor = picker ?: return height
        if (height > ROW) {
            editor.x = x
            editor.y = y + ROW
            editor.width = width
            ScissorUtil.withScissor(x, editor.y, width, height - ROW) {
                editor.render(matrix, mouseX, mouseY, dt)
            }
        }
        return height
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button != 0 || !inside(mouseX, mouseY, x, y, width, height)) return false
        if (mouseY >= y + ROW) return expanded && picker?.mouseClicked(mouseX, mouseY, button) == true
        expanded = !expanded
        if (expanded) picker = ColorPickerWindow(colorSetting, x, y + ROW) else picker?.close()
        return true
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double) {
        if (expanded) picker?.mouseDragged(mouseX, mouseY, button)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) {
        picker?.mouseReleased(button)
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int) =
        expanded && picker?.keyPressed(keyCode, scanCode, modifiers) == true

    override fun charTyped(event: CharacterEvent) = expanded && picker?.charTyped(event) == true
}
