package meow.ancient.module

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.extensions.Category
import meow.ancient.client.extensions.SafeClientContext
import meow.ancient.client.interfaces.IToggable
import meow.ancient.client.gui.hud.HudNotificationCenter
import meow.ancient.client.util.other.color.Color4b
import meow.ancient.event.EventManager
import meow.ancient.module.setting.*

open class Module(
    val name: String,
    val category: Category,
    var key: Int = InputConstants.UNKNOWN.value
) : IToggable {
    private var enabled = false
    private var toggleDepth = 0
    var state: Boolean
        get() = enabled
        set(value) = setEnabled(value)
    var isExpanded = false
    val settings: MutableList<Setting<*>> = ArrayList()

    override fun isEnabled(): Boolean {
        return enabled
    }

    override fun setEnabled(value: Boolean) {
        setEnabled(value, true)
    }

    protected fun setEnabled(value: Boolean, notify: Boolean) {
        if (value == enabled) return

        val previousState = enabled
        val outermost = toggleDepth++ == 0
        try {
            enabled = value
            if (value) {
                superEnable()
                onEnable()
            } else {
                superDisable()
                onDisable()
            }
        } finally {
            toggleDepth--
        }
        if (notify && outermost && enabled != previousState) {
            HudNotificationCenter.moduleToggled(name, enabled)
            meow.ancient.module.modules.render.ClientSoundsModule.play(enabled)
        }
    }

    override fun toggle() {
        setEnabled(!enabled)
    }

    private fun superDisable() {
        EventManager.unregister(this)
    }

    private fun superEnable() {
        EventManager.register(this)
    }

    open fun onDisable() {}
    open fun onEnable() {}

    inline fun <R> safeRun(block: SafeClientContext.() -> R): R? =
        meow.ancient.client.extensions.safeRun(block)

    fun <T : Setting<*>> register(setting: T): T {
        if (!settings.contains(setting)) {
            setting.moduleName = name
            settings.add(setting)
        }
        return setting
    }

    fun text(
        name: String,
        value: String,
        maxLength: Int = 256,
        isVisible: () -> Boolean = { true }
    ) = register(TextSetting(name, value, maxLength, isVisible))

    fun <T> picker(
        name: String,
        value: Set<String>,
        catalog: PickerCatalog<T>,
        isVisible: () -> Boolean = { true }
    ) = register(PickerSetting(name, value, catalog, isVisible))

    fun checkboxPicker(
        name: String,
        options: Collection<String>,
        defaultSelected: Set<String> = emptySet(),
        isVisible: () -> Boolean = { true }
    ): PickerSetting<String> = register(
        PickerSetting(name, defaultSelected, PickerCatalog.of(name, options), isVisible)
    )

    fun checkboxPicker(
        name: String,
        options: Map<String, String>,
        defaultSelected: Set<String> = emptySet(),
        isVisible: () -> Boolean = { true }
    ): PickerSetting<String> = register(
        PickerSetting(name, defaultSelected, PickerCatalog.of(name, options), isVisible)
    )

    fun checkboxPicker(
        name: String,
        vararg options: String,
        defaultSelected: Set<String> = emptySet(),
        isVisible: () -> Boolean = { true }
    ): PickerSetting<String> = checkboxPicker(name, options.toList(), defaultSelected, isVisible)

    fun <T> checkboxPicker(
        name: String,
        catalog: PickerCatalog<T>,
        defaultSelected: Set<String> = emptySet(),
        isVisible: () -> Boolean = { true }
    ): PickerSetting<T> = register(
        PickerSetting(name, defaultSelected, catalog, isVisible)
    )
    fun targets(
        name: String = "Targets",
        value: Set<String> = setOf("minecraft:player"),
        isVisible: () -> Boolean = { true }
    ) = register(TargetSetting(name, value, isVisible))


    fun boolean(
        name: String,
        value: Boolean,
        isVisible: () -> Boolean = { true }
    ) = register(BooleanSetting(name, value, isVisible))

    fun booleanSetting(
        name: String,
        value: Boolean,
        isVisible: () -> Boolean = { true }
    ) = boolean(name, value, isVisible)

    fun number(
        name: String,
        value: Double,
        min: Double,
        max: Double,
        step: Double = 0.1,
        precision: Int = 1,
        unit: String = "",
        isVisible: () -> Boolean = { true },
        limitMax: Boolean = true
    ) = register(NumberSetting(name, value, min, max, step, precision, unit, isVisible, limitMax))

    fun numberSetting(
        name: String,
        value: Double,
        min: Double,
        max: Double,
        step: Double = 0.1,
        precision: Int = 1,
        unit: String = "",
        isVisible: () -> Boolean = { true }
    ) = number(name, value, min, max, step, precision, unit, isVisible)

    inline fun <reified E : Enum<E>> enum(
        name: String,
        defaultValue: E,
        noinline nameMapper: (E) -> String = { it.name },
        noinline isVisible: () -> Boolean = { true }
    ): EnumSetting<E> = register(
        EnumSetting(name, defaultValue, enumValues<E>(), nameMapper, isVisible)
    )

    inline fun <reified E : Enum<E>> enumSetting(
        name: String,
        defaultValue: E,
        noinline nameMapper: (E) -> String = { it.name },
        noinline isVisible: () -> Boolean = { true }
    ): EnumSetting<E> = enum(name, defaultValue, nameMapper, isVisible)

    fun mode(
        name: String,
        value: String,
        modes: List<String>,
        isVisible: () -> Boolean = { true }
    ) = register(ModeSetting(name, value, modes, isVisible))

    fun modeSetting(
        name: String,
        value: String,
        modes: List<String>,
        isVisible: () -> Boolean = { true }
    ) = mode(name, value, modes, isVisible)

    fun multiMode(
        name: String,
        value: Set<String>,
        modes: List<String>,
        isVisible: () -> Boolean = { true }
    ) = register(MultiModeSetting(name, value, modes, isVisible))

    fun multiModeSetting(
        name: String,
        value: Set<String>,
        modes: List<String>,
        isVisible: () -> Boolean = { true }
    ) = multiMode(name, value, modes, isVisible)

    fun color(
        name: String,
        value: Color4b,
        hasAlpha: Boolean = true,
        isVisible: () -> Boolean = { true }
    ) = register(ColorSetting(name, value, hasAlpha, isVisible))

    fun colorSetting(
        name: String,
        value: Color4b,
        hasAlpha: Boolean = true,
        isVisible: () -> Boolean = { true }
    ) = color(name, value, hasAlpha, isVisible)

    fun color(
        name: String,
        r: Int,
        g: Int,
        b: Int,
        a: Int = 255,
        hasAlpha: Boolean = true,
        isVisible: () -> Boolean = { true }
    ) = register(ColorSetting(name, r, g, b, a, hasAlpha, isVisible))

    fun colorPicker(
        name: String,
        value: Color4b,
        hasAlpha: Boolean = true,
        isVisible: () -> Boolean = { true }
    ) = color(name, value, hasAlpha, isVisible)

    fun colorPicker(
        name: String,
        r: Int,
        g: Int,
        b: Int,
        a: Int = 255,
        hasAlpha: Boolean = true,
        isVisible: () -> Boolean = { true }
    ) = color(name, r, g, b, a, hasAlpha, isVisible)

    fun keybind(
        name: String,
        value: Int = InputConstants.UNKNOWN.value,
        isVisible: () -> Boolean = { true }
    ) = register(KeybindSetting(name, value, isVisible))

    fun keybindSetting(
        name: String,
        value: Int = InputConstants.UNKNOWN.value,
        isVisible: () -> Boolean = { true }
    ) = keybind(name, value, isVisible)
}
