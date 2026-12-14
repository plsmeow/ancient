package meow.ancient.client.gui.material.components

import meow.ancient.client.i18n.optionLabel
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.module.setting.EnumSetting
import meow.ancient.module.setting.ModeSetting
import meow.ancient.module.setting.MultiModeSetting
import meow.ancient.module.setting.Setting
import org.joml.Matrix4f

class ModeComponent(
    setting: Setting<*>,
    private val modes: List<String>,
    private val isSelected: (String) -> Boolean,
    private val onSelect: (String) -> Unit
) : SettingComponent(setting) {

    constructor(modeSetting: ModeSetting) : this(
        setting = modeSetting,
        modes = modeSetting.modes,
        isSelected = modeSetting::isMode,
        onSelect = modeSetting::set
    )

    constructor(multiModeSetting: MultiModeSetting) : this(
        setting = multiModeSetting,
        modes = multiModeSetting.modes,
        isSelected = multiModeSetting::isSelected,
        onSelect = multiModeSetting::toggle
    )

    constructor(enumSetting: EnumSetting<*>) : this(
        setting = enumSetting,
        modes = enumSetting.modes,
        isSelected = { enumSetting.isMode(it) },
        onSelect = { enumSetting.selectByName(it) }
    )

    private val multiple = setting is MultiModeSetting
    private val menu = Dropdown(modes, isSelected, multiple,
        label = { optionLabel(setting.moduleName, setting.name, it) }, select = onSelect)
    private val fieldWidth get() = width * 0.54f
    private val left get() = x + width - fieldWidth
    private val title = MarqueeText()

    override fun render(matrix: Matrix4f, x: Float, y: Float, width: Float, mouseX: Int, mouseY: Int, dt: Float): Float {
        this.x = x
        this.y = y
        this.width = width
        height = rowHeight(width)
        val open = Dropdown.active === menu
        val hot = inside(mouseX.toDouble(), mouseY.toDouble(), x, y, width, height)
        val summary = if (multiple) "${modes.count(isSelected)} / ${modes.size}"
            else modes.firstOrNull(isSelected) ?: "None"
        title.render(matrix, setting.displayName, x + 2f, y + (height - FONT) / 2 - 0.4f, left - x - 5f, FONT, colors.onSurface, hot, dt)
        val fill = if (open || hot) colors.surfaceContainer.interpolateTo(colors.primary, 0.10) else colors.surfaceContainer
        RenderUtils.roundedRectWithBorder(matrix, left, y + 1f, fieldWidth, height - 2f, fill,
            2.5f, 0.55f, colors.outlineVariant, rect)
        menu.renderValue(matrix, summary, left + 5f, y + height / 2, fieldWidth - 15f)
        matrix.arrow(x + width - 7f, y + height / 2, open)
        return height
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button != 0 || !inside(mouseX, mouseY, x, y, width, height)) return false
        menu.open(left, y, fieldWidth, height)
        return true
    }
}
