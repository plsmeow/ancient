package meow.ancient.client.gui.material

import meow.ancient.client.extensions.categories
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.material.components.ModuleBrowser
import meow.ancient.client.util.other.color.Color4b
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.engine.controls.ClientRenderPipeline
import meow.ancient.client.util.render.engine.controls.MatrixControl
import meow.ancient.module.modules.render.ClickGuiModule
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

object ClickGuiAnimation {
    private class Flight(val dx: Float, val dy: Float, val arc: Float, val delay: Float, val duration: Float)

    private var start = 0L
    private var closing: ModuleBrowser? = null
    private var flights = emptyList<Flight>()
    val isClosing get() = closing != null
    private val elapsed get() = (System.nanoTime() - start) / 1_000_000_000f
    private val duration get() = if (isClosing) 0.32f else 0.38f
    val finished get() = start == 0L || elapsed >= duration

    private fun begin() {
        val horizontal = ClickGuiModule.animationType == "Horizontal"
        val distance = hypot(mc.window.guiScaledWidth.toFloat(), mc.window.guiScaledHeight.toFloat()) + 8f
        flights = List(categories.size) { i ->
            if (horizontal) {
                val dy = (mc.window.guiScaledHeight + 4f) * if (i % 2 == 0) -1f else 1f
                Flight(0f, dy, 0f, 0f, 1f)
            } else {
                val angle = Random.nextDouble(2 * PI).toFloat()
                val delay = Random.nextFloat() * 0.12f
                Flight(cos(angle) * distance, sin(angle) * distance, (Random.nextFloat() - 0.5f) * 150f,
                    delay, 1f - delay - Random.nextFloat() * 0.12f)
            }
        }
        start = System.nanoTime()
    }

    fun open() {
        closing = null
        if (ClickGuiModule.animations) begin() else finishOpen()
    }

    fun finishOpen() { start = 0L }

    // One timestamp for every panel and the toolbar, even when rendering a long list.
    fun frame(): Float {
        if (start == 0L) return 1f
        val t = (elapsed / duration).coerceIn(0f, 1f)
        if (!isClosing && t == 1f) finishOpen()
        return t
    }

    fun toolbarOffset(t: Float): Float {
        val away = if (isClosing) t else 1f - t
        return -40f * away * away * away
    }

    internal fun offset(index: Int, t: Float, apply: (Float, Float) -> Unit) {
        if (t == 1f && !isClosing) return
        val f = flights[index]
        val p = ((t - f.delay) / f.duration).coerceIn(0f, 1f)
        val away = if (isClosing) p else 1f - p
        val travel = away * away * (1.45f * away - 0.45f)
        val bend = sin(PI.toFloat() * away) * f.arc / hypot(f.dx, f.dy)
        apply(f.dx * travel - f.dy * bend, f.dy * travel + f.dx * bend)
    }

    internal fun close(browser: ModuleBrowser) {
        closing = browser
        begin()
    }

    fun finishClose() {
        closing = null
        start = 0L
    }

    fun renderClosing(gfx: GuiGraphicsExtractor, dt: Float) {
        val browser = closing ?: return
        if (mc.gui.screen() === ClickGuiScreen) return
        if (finished) return finishClose()
        val matrix = MatrixControl.matrix4fStack
        if (ClickGuiModule.blur && mc.options.getMenuBackgroundBlurriness() == 0) {
            RenderUtils.rect(matrix, 0f, 0f, mc.window.guiScaledWidth.toFloat(), mc.window.guiScaledHeight.toFloat(),
                Color4b(0, 0, 0, (80 * (1f - frame())).toInt()), ClientRenderPipeline.LOW)
        }
        gfx.nextStratum()
        browser.render(matrix, -1, -1, dt)
    }
}
