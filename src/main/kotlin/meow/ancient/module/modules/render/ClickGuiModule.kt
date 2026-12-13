package meow.ancient.module.modules.render

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.extensions.RENDER
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.material.ClickGuiScreen
import meow.ancient.module.Module

object ClickGuiModule : Module(
    name = "ClickGUI",
    category = RENDER,
    key = InputConstants.KEY_RSHIFT
) {
    val blur by boolean(
        name = "Background Scrim",
        value = true
    )

    val backgroundOpacity by number(
        name = "Background Opacity",
        value = 100.0,
        min = 0.0,
        max = 100.0,
        step = 1.0,
        precision = 0,
        unit = "%"
    )

    val animations by boolean(
        name = "Animations",
        value = true
    )

    val animationType by mode("Motion", "Random", listOf("Random", "Horizontal")) { animations }

    override fun toggle() {
        if (state && mc.gui.screen() === ClickGuiScreen) {
            ClickGuiScreen.onClose()
            return
        }
        super.toggle()
    }

    override fun onEnable() {
        val screen = mc.gui.screen()
        if (screen !== ClickGuiScreen) {
            ClickGuiScreen.parentScreen = screen
        }
        mc.gui.setScreen(ClickGuiScreen)
    }

    private var removingScreen = false

    fun onScreenRemoved() {
        removingScreen = true
        try {
            setEnabled(value = false, notify = false)
        } finally {
            removingScreen = false
        }
    }

    override fun onDisable() {
        if (!removingScreen && mc.gui.screen() === ClickGuiScreen) {
            val parent = ClickGuiScreen.parentScreen
            ClickGuiScreen.parentScreen = null
            mc.gui.setScreen(parent)
        }
    }
}
