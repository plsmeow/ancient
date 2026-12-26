package meow.ancient.client.util.render

import meow.ancient.client.config.ClientStorage
import net.minecraft.network.chat.Component
import org.slf4j.LoggerFactory
import java.io.IOException

object MenuBackground {
    private val file = ClientStorage.root.resolve("menu-background.txt")
    val styles = listOf("OFF") + SkyShaderRenderer.styles
    var index = try {
        if (file.isFile) styles.indexOf(file.readText().trim()).coerceAtLeast(0) else 0
    } catch (error: IOException) {
        LoggerFactory.getLogger(MenuBackground::class.java).warn("Cannot read menu background", error)
        0
    }
        private set

    val enabled get() = index != 0

    fun label(): Component = Component.literal("Shaders: ${styles[index]}")

    fun cycle() {
        select((index + 1) % styles.size)
    }

    fun select(selected: Int) {
        index = selected
        try {
            file.writeText(styles[index])
        } catch (error: IOException) {
            LoggerFactory.getLogger(MenuBackground::class.java).warn("Cannot save menu background", error)
        }
    }

    fun render(): Boolean = enabled && SkyShaderRenderer.renderMenu(index - 1)
}
