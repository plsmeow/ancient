package meow.ancient.client.gui.material.components

import meow.ancient.client.i18n.localized
import meow.ancient.client.i18n.tr
import meow.ancient.client.gui.material.ClickGuiScreen
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.module.setting.MinecraftPickerCatalogs
import meow.ancient.module.setting.PickerCatalog
import meow.ancient.module.setting.PickerSetting
import meow.ancient.module.setting.Setting
import meow.ancient.module.setting.TargetSetting
import org.joml.Matrix4f

class PickerComponent private constructor(
    private val selection: Setting<Set<String>>,
    private val catalog: PickerCatalog<*>
) : SettingComponent(selection) {
    constructor(setting: PickerSetting<*>) : this(setting, setting.catalog)
    constructor(setting: TargetSetting) : this(setting, MinecraftPickerCatalogs.entities)

    override fun render(matrix: Matrix4f, x: Float, y: Float, width: Float, mouseX: Int, mouseY: Int, dt: Float): Float {
        this.x = x
        this.y = y
        this.width = width
        height = ROW
        val ids = selection.value
        val label = when (ids.size) {
            0 -> tr("Select")
            1 -> catalog.find(ids.first())?.label ?: ids.first()
            else -> localized("${ids.size} items", "Выбрано: ${ids.size}")
        }
        val mid = x + width * 0.48f
        matrix.label(setting.displayName, x + 2f, y + 7.5f, maxWidth = mid - x - 5f)
        RenderUtils.roundedRect(matrix, mid, y + 1f, width * 0.52f, 13f, colors.surfaceContainer, 2.5f, rect)
        matrix.label(label, mid + 5f, y + 7.5f, colors.primary, 6.7f, width * 0.52f - 18f)
        matrix.label("›", x + width - 9f, y + 7f, colors.primary, 10f)
        return height
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button != 0 || !inside(mouseX, mouseY, x, y, width, height)) return false
        ClickGuiScreen.openPicker(PickerWindow(selection, catalog))
        return true
    }
}
