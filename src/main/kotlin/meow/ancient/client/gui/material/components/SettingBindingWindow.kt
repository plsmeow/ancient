package meow.ancient.client.gui.material.components

import meow.ancient.client.i18n.tr
import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.config.ConfigManager
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.bind.SettingBindingManager
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.module.setting.KeybindSetting
import meow.ancient.module.setting.Setting
import meow.ancient.module.setting.SettingBindMode
import meow.ancient.module.setting.SettingBinding
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import org.joml.Matrix4f

class SettingBindingWindow(val setting: Setting<*>, private var x: Float, private var y: Float) {
    private val valueSetting = SettingBindingManager.createValueSetting(setting)
    private val editor = SettingComponentFactory.create(valueSetting)
    private var key = setting.binding?.key ?: InputConstants.UNKNOWN.value
    private var mode = setting.binding?.mode ?: SettingBindMode.HOLD
    private var visible = setting.binding?.visible ?: true
    private val modes = Dropdown(SettingBindMode.entries.map { it.displayName }, { it == mode.displayName }) { name ->
        mode = SettingBindMode.entries.first { it.displayName == name }
        dirty = true
        commit()
    }
    private var dirty = false
    private val width = 168f
    private val step = 13f
    private val keyY get() = y + 19f
    private val modeY get() = keyY + step
    private val visibleY get() = modeY + step
    private val valueY get() = visibleY + step + 18f
    private val valueHeight get() = editor.rowHeight(width - 14f)
    private val height get() = valueY - y + valueHeight + 6f
    private var dragging = false
    private var dragX = 0f
    private var dragY = 0f
    private var editorCaptured = false
    var isListening = false
        private set
    var closed = false
        private set

    init {
        valueSetting.addListener { dirty = true }
        bounds()
    }

    fun owns(candidate: Setting<*>): Boolean = candidate === valueSetting

    private fun bounds() {
        x = x.coerceIn(3f, (mc.window.guiScaledWidth - width - 3f).coerceAtLeast(3f))
        y = y.coerceIn(3f, (mc.window.guiScaledHeight - height - 3f).coerceAtLeast(3f))
    }

    fun render(matrix: Matrix4f, mouseX: Int, mouseY: Int, dt: Float, interactive: Boolean) {
        if (editor is ColorComponent) editor.animate(dt)
        bounds()
        RenderUtils.currentGraphics?.nextStratum()
        matrix.panel(x, y, width, height, true)
        val mx = if (interactive) mouseX else -1
        val my = if (interactive) mouseY else -1
        matrix.label(setting.displayName, x + 8f, y + 9f, colors.primary, 7.5f, width - 54f, true)
        if (setting.binding != null) matrix.label(tr("Remove"), x + width - 49f, y + 9f, colors.error, 6.4f, overlay = true)
        matrix.label("×", x + width - 13f, y + 9f, colors.onSurfaceVariant, 10f, overlay = true)
        matrix.divider(x + 7f, y + 17f, width - 14f, true)
        for (i in 0..2) {
            val row = keyY + i * step
            if (inside(mx.toDouble(), my.toDouble(), x, row, width, step)) {
                RenderUtils.roundedRect(matrix, x + 4f, row, width - 8f, step, colors.stateHover, 2f, popup)
            }
        }
        matrix.label(tr("Key"), x + 8f, keyY + step / 2, overlay = true)
        matrix.label(tr("Activation"), x + 8f, modeY + step / 2, overlay = true)
        matrix.label(tr("Show in HUD"), x + 8f, visibleY + step / 2, overlay = true)
        val left = x + 77f
        RenderUtils.roundedRect(matrix, left, keyY + 1f, 83f, step - 2f,
            if (isListening) colors.primary.alpha(35) else colors.surfaceContainerHigh, 2f, popup)
        matrix.label(if (isListening) tr("Press key or mouse…") else tr(KeybindSetting.formatKey(key)), left + 5f,
            keyY + step / 2, colors.tertiary, 6.6f, 74f, true)
        RenderUtils.roundedRect(matrix, left, modeY + 1f, 83f, step - 2f, colors.surfaceContainerHigh, 2f, popup)
        modes.renderValue(matrix, mode.displayName, left + 5f, modeY + step / 2, 64f, true)
        matrix.arrow(left + 76f, modeY + step / 2, Dropdown.active === modes)
        ToggleSwitch.render(matrix, x + width - 25f, visibleY + (step - ToggleSwitch.HEIGHT) / 2, if (visible) 1f else 0f, popup)
        matrix.divider(x + 7f, visibleY + step + 2f, width - 14f, true)
        matrix.label(tr("Active value"), x + 8f, valueY - 7f, colors.onSurfaceVariant, 6.5f, overlay = true)
        RenderUtils.currentGraphics?.nextStratum()
        editor.render(matrix, x + 7f, valueY, width - 14f, mx, my, dt)
    }

    fun mouseClicked(event: MouseButtonEvent, button: Int) {
        val mx = event.x()
        val my = event.y()
        if (isListening) {
            if (event.button() in 1..7) {
                key = KeybindSetting.fromMouseButton(event.button())
                isListening = false
                dirty = true
                commit()
            }
            return
        }
        if (!inside(mx, my, x, y, width, height)) return close()
        CustomTextField.blurOutside(mx, my)
        if (inside(mx, my, x + 7f, valueY, width - 14f, valueHeight)) {
            editorCaptured = editor.mouseClicked(mx, my, button, event.modifiers())
            commit()
            return
        }
        releaseEditorInput()
        if (button != 0) return
        when {
            my < y + 18f && mx >= x + width - 18f -> close()
            my < y + 18f && mx >= x + width - 52f && setting.binding != null -> {
                dirty = false
                SettingBindingManager.clear(setting)
                ConfigManager.saveCurrentConfig()
                closed = true
            }
            my < y + 18f -> {
                dragging = true
                dragX = mx.toFloat() - x
                dragY = my.toFloat() - y
            }
            my < modeY -> isListening = true
            my < visibleY -> modes.open(x + 77f, modeY, 83f, step)
            my < visibleY + step -> {
                visible = !visible
                dirty = true
            }
        }
        commit()
    }

    fun mouseReleased(event: MouseButtonEvent, button: Int) {
        dragging = false
        editor.mouseReleased(event.x(), event.y(), button)
        editorCaptured = false
        commit()
    }

    fun mouseDragged(event: MouseButtonEvent, button: Int, deltaX: Double, deltaY: Double) {
        if (dragging && button == 0) {
            x = event.x().toFloat() - dragX
            y = event.y().toFloat() - dragY
            bounds()
        } else if (editorCaptured) editor.mouseDragged(event.x(), event.y(), button, deltaX, deltaY)
    }

    fun keyPressed(event: KeyEvent) {
        val code = event.key()
        if (isListening) {
            isListening = false
            if (code == InputConstants.KEY_ESCAPE) return
            key = if (code == InputConstants.KEY_DELETE || code == InputConstants.KEY_BACKSPACE) InputConstants.UNKNOWN.value else code
            dirty = true
        } else if (!editor.keyPressed(code, event.keycode(), event.modifiers()) && code == InputConstants.KEY_ESCAPE) {
            close()
        }
        commit()
    }

    fun charTyped(event: CharacterEvent) {
        if (!isListening) editor.charTyped(event)
        commit()
    }

    fun releaseEditorInput(applyNumber: Boolean = true) {
        isListening = false
        dragging = false
        editorCaptured = false
        editor.mouseReleased(-1.0, -1.0, 0)
        when (val component = editor) {
            is NumberComponent -> component.stopEditing(apply = applyNumber)
            is TextComponent -> component.blur()
        }
    }

    fun commit() {
        if (!dirty) return
        SettingBindingManager.configure(setting, SettingBinding(key, mode, valueSetting.serialize(), visible))
        ConfigManager.saveCurrentConfig()
        dirty = false
    }

    fun close() {
        if (closed) return
        releaseEditorInput()
        commit()
        closed = true
    }
}
