package meow.ancient.client.gui.material.components

import com.mojang.blaze3d.platform.InputConstants
import com.mojang.blaze3d.platform.cursor.CursorTypes
import meow.ancient.client.config.ConfigManager
import meow.ancient.client.gui.material.AnimFloat
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.font.Fonts
import meow.ancient.module.modules.render.ClickGuiModule
import meow.ancient.module.setting.NumberSetting
import net.minecraft.client.input.CharacterEvent
import org.joml.Matrix4f
import java.util.Locale

class NumberComponent(private val numSetting: NumberSetting) : SettingComponent(numSetting) {
    private var isDragging = false
    private val fraction get() = ((numSetting.value - numSetting.min) /
        (numSetting.max - numSetting.min).coerceAtLeast(0.0001)).coerceIn(0.0, 1.0).toFloat()
    private val position = AnimFloat(speed = 22f)
    private var sliding = false
    private val thumbAnim = AnimFloat()
    private val editAnim = AnimFloat(speed = 22f)
    private val inputWidth = AnimFloat(36f, speed = 26f)
    private val labelMarquee = MarqueeText()
    private val field = CustomTextField(maxLength = 12, filterEdit = { text ->
        val value = text.replace(',', '.')
        val digits = if (numSetting.min < 0) value.removePrefix("-") else value
        value.takeIf {
            digits.all { it in '0'..'9' || it == '.' } &&
                digits.count { it == '.' } <= (if (numSetting.precision > 0) 1 else 0)
        }
    }, onFinish = { text, apply ->
        if (apply) text.toDoubleOrNull()?.let {
            numSetting.set(it)
            ConfigManager.saveCurrentConfig()
        }
    })
    val isEditing get() = field.isFocused
    private val trackX get() = x + 2f
    private val trackWidth get() = width - 4f

    fun stopEditing(apply: Boolean = true) = field.blur(apply)

    override fun render(matrix: Matrix4f, x: Float, y: Float, width: Float, mouseX: Int, mouseY: Int, dt: Float): Float {
        this.x = x
        this.y = y
        this.width = width
        height = rowHeight(width)
        val hot = inside(mouseX.toDouble(), mouseY.toDouble(), x, y, width, height)
        val progress = thumbAnim.update(if (hot || isDragging) 1f else 0f, dt)
        val editTarget = if (isEditing) 1f else 0f
        if (!ClickGuiModule.animations) editAnim.setImmediate(editTarget)
        val edit = editAnim.update(editTarget, dt)
        if (isEditing || edit > 0.04f) {
            val desired = (Fonts.google_sans_regular.width(field.text, FONT) + 18f).coerceIn(36f, 68f)
            if (!ClickGuiModule.animations) inputWidth.setImmediate(desired)
            val fieldWidth = minOf(inputWidth.update(desired, dt), width * 0.56f) * (0.72f + 0.28f * edit)
            labelMarquee.render(matrix, numSetting.displayName, trackX, y + 5.5f, width - fieldWidth - 8f,
                FONT, colors.onSurface, hot, dt)
            field.setBounds(x + width - 2f - fieldWidth, y + 2f, fieldWidth, 15f)
            field.render(matrix, dt)
            if (isEditing && hot) RenderUtils.currentGraphics?.requestCursor(CursorTypes.IBEAM)
            return height
        }

        val value = numSetting.getFormattedValue()
        val valueWidth = Fonts.google_sans_medium.width(value, FONT)
        labelMarquee.render(matrix, numSetting.displayName, trackX, y + 1f, width - valueWidth - 10f,
            FONT, colors.onSurface, hot, dt)
        matrix.label(value, x + width - 2f - valueWidth, y + 5f, colors.primary)
        val target = fraction
        if (!sliding || !ClickGuiModule.animations) position.setImmediate(target)
        val fill = trackWidth * position.update(target, dt)
        sliding = position.value != target
        RenderUtils.roundedRect(matrix, trackX, y + 13.5f, trackWidth, 1.7f, colors.surfaceContainerHighest, 0.85f, rect)
        if (fill > 0.5f) RenderUtils.roundedRect(matrix, trackX, y + 13.5f, fill, 1.7f, colors.primary, 0.85f, rect)
        val radius = 2.2f + progress * 0.7f
        RenderUtils.roundedRect(matrix, trackX + fill - radius, y + 14.35f - radius,
            radius * 2f, radius * 2f, colors.primary, radius, rect)
        return height
    }

    private fun updateValueFromMouse(mouseX: Double) {
        val pct = ((mouseX - trackX) / trackWidth).coerceIn(0.0, 1.0)
        numSetting.set(numSetting.min + pct * (numSetting.max - numSetting.min))
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) = mouseClicked(mouseX, mouseY, button, 0)

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int, modifiers: Int): Boolean {
        if (button != 0 || !inside(mouseX, mouseY, x, y, width, height)) return false
        if (modifiers and InputConstants.MOD_CONTROL != 0) {
            if (isEditing) {
                stopEditing()
            } else {
                isDragging = false
                val value = String.format(Locale.US, "%.${numSetting.precision}f", numSetting.value)
                field.setText(if ('.' in value) value.trimEnd('0').trimEnd('.') else value)
                field.focus()
                field.selectAll()
            }
        } else if (isEditing) {
            if (!field.mouseClicked(mouseX, mouseY, button)) stopEditing()
        } else if (editAnim.value <= 0.04f) {
            isDragging = true
            sliding = true
            updateValueFromMouse(mouseX)
        }
        return true
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) {
        field.mouseReleased(button)
        if (button == 0) isDragging = false
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double) {
        if (isDragging && button == 0) {
            sliding = false
            updateValueFromMouse(mouseX)
        } else field.mouseDragged(mouseX, button)
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int) = field.keyPressed(keyCode, scanCode, modifiers)
    override fun charTyped(event: CharacterEvent) = field.charTyped(event)
}
