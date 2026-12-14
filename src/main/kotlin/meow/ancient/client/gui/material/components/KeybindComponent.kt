package meow.ancient.client.gui.material.components

import meow.ancient.client.i18n.tr
import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.config.ConfigManager
import meow.ancient.client.gui.material.ClickGuiScreen
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.font.Fonts
import meow.ancient.module.setting.KeybindSetting
import org.joml.Matrix4f

class KeybindComponent(val keySetting: KeybindSetting) : SettingComponent(keySetting) {
    var isListening = false
        private set

    fun stopListening() {
        isListening = false
    }

    override fun render(
        matrix: Matrix4f,
        x: Float,
        y: Float,
        width: Float,
        mouseX: Int,
        mouseY: Int,
        dt: Float
    ): Float {
        this.x = x
        this.y = y
        this.width = width
        height = ROW
        val key = if (isListening) tr("Press key…") else tr(keySetting.getKeyName())
        val w = (Fonts.google_sans_medium.width(key, 6.7f) + 10f).coerceAtMost(width * 0.55f)
        matrix.label(setting.displayName, x + 2f, y + height / 2, maxWidth = width - w - 6f)
        RenderUtils.roundedRect(matrix, x + width - w, y + 1.5f, w, height - 3f,
            if (isListening) colors.primary.alpha(35) else colors.surfaceContainer, 2f, rect)
        matrix.label(key, x + width - w + 5f, y + height / 2, colors.primary, 6.7f, w - 8f)
        return height
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (isListening) {
            if (button > InputConstants.MOUSE_BUTTON_MIDDLE) {
                keySetting.set(KeybindSetting.fromMouseButton(button))
                isListening = false
                ConfigManager.saveCurrentConfig()
                return true
            }
            isListening = false
            return true
        } else if ((button == 0 || button == 2) && isHovered(mouseX, mouseY, x, y, width, height)) {
            val nextListening = !isListening
            ClickGuiScreen.clearAllListening()
            isListening = nextListening
            return true
        }
        return false
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (isListening) {
            if (keyCode == InputConstants.KEY_ESCAPE || keyCode == InputConstants.KEY_BACKSPACE || keyCode == InputConstants.KEY_DELETE) {
                keySetting.set(InputConstants.UNKNOWN.value)
            } else {
                keySetting.set(keyCode)
            }
            isListening = false
            ConfigManager.saveCurrentConfig()
            return true
        }
        return false
    }
}
