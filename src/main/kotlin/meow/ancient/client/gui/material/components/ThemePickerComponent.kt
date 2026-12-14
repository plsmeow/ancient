package meow.ancient.client.gui.material.components

import meow.ancient.client.i18n.tr
import meow.ancient.client.gui.material.ClickGuiScreen
import meow.ancient.client.gui.material.ThemeManager
import meow.ancient.client.util.render.RenderUtils
import org.joml.Matrix4f

internal class ThemePickerComponent {
    private var x = 0f
    private var y = 0f
    private var width = 0f
    private val themes = ThemeManager.presets.associateBy { it.name }
    private val menu = Dropdown(themes.keys.toList() + listOf("Custom", "Edit custom…"),
        { it == colors.name }, swatch = { name ->
            themes[name]?.primary ?: if (name == "Custom") ThemeManager.customPrimary else null
        }) { name ->
        when (name) {
            "Custom" -> ThemeManager.selectCustom()
            "Edit custom…" -> ClickGuiScreen.activeColorPicker = ColorPickerWindow.theme(x + width, y + ROW + 4f)
            else -> ThemeManager.selectPreset(name)
        }
    }

    fun render(matrix: Matrix4f, x: Float, y: Float, width: Float) {
        this.x = x
        this.y = y
        this.width = width
        RenderUtils.roundedRect(matrix, x + 5f, y + 4.5f, 6f, 6f, colors.primary, 1.5f, rect)
        matrix.label(tr("Theme"), x + 16f, y + 7.5f, colors.onSurfaceVariant, 6.7f)
        menu.renderValue(matrix, colors.name, x + 41f, y + 7.5f, width - 54f)
        matrix.arrow(x + width - 7f, y + 7.5f, Dropdown.active === menu || ClickGuiScreen.activeColorPicker != null)
    }

    fun click(mx: Double, my: Double): Boolean {
        if (!inside(mx, my, x, y, width, ROW)) return false
        menu.open(x, y, width, ROW)
        return true
    }
}
