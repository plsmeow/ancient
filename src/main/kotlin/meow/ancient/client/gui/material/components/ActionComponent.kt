package meow.ancient.client.gui.material.components

import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.engine.controls.ClientRenderPipeline
import meow.ancient.client.util.render.font.Fonts
import meow.ancient.module.setting.ActionSetting
import org.joml.Matrix4f

class ActionComponent(private val actionSetting: ActionSetting) : SettingComponent(actionSetting) {
    override fun render(matrix: Matrix4f, x: Float, y: Float, width: Float, mouseX: Int, mouseY: Int, dt: Float): Float {
        this.x = x
        this.y = y
        this.width = width
        height = rowHeight(width)
        val palette = M3Theme.current
        val hovered = isHovered(mouseX.toDouble(), mouseY.toDouble(), x, y, width, height)
        RenderUtils.roundedRect(matrix, x + 1f, y + 1f, width - 2f, height - 2f,
            if (hovered) palette.stateHover else palette.primary.alpha(18), 2.5f, ClientRenderPipeline.WINDOW_RECT)
        val title = fitText(setting.displayName, width - 18f, 7f, 6.5f)
        Fonts.google_sans_medium.drawCenteredString(matrix, title.text, x + width * 0.5f, y + 5f, title.size,
            palette.primary, false, ClientRenderPipeline.WINDOW_TEXT)
        return height
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button != 0 || !isHovered(mouseX, mouseY, x, y, width, height)) return false
        actionSetting.action()
        return true
    }
}
