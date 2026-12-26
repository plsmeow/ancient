package meow.ancient.client.gui

import meow.ancient.client.util.render.MenuBackground
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component

class ShaderPickerScreen(private val parent: Screen, private val source: Button) : Screen(Component.literal("Shaders")) {
    override fun init() {
        val left = width / 2 - 112
        val top = height / 2 - 70
        MenuBackground.styles.forEachIndexed { index, name ->
            val label = Component.literal(name)
            if (index == MenuBackground.index) label.withStyle(ChatFormatting.GREEN)
            val slot = if (index == 0) MenuBackground.styles.lastIndex else index - 1
            addRenderableWidget(Button.builder(label) {
                MenuBackground.select(index)
                source.message = MenuBackground.label()
                onClose()
            }.bounds(left + slot % 2 * 114, top + slot / 2 * 24, 110, 20).build())
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK) { onClose() }
            .bounds(left + 114, top + MenuBackground.styles.lastIndex / 2 * 24, 110, 20).build())
    }

    override fun onClose() {
        minecraft.gui.setScreen(parent)
    }
}
