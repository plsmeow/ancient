package meow.ancient.module.modules.render

import meow.ancient.client.extensions.RENDER
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.render.CrosshairMotion
import meow.ancient.client.util.render.CrosshairRenderState
import meow.ancient.client.util.render.CrosshairTrailProjection
import meow.ancient.module.Module
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.util.Mth
import net.minecraft.world.entity.player.Player
import org.joml.Matrix4f

object CrosshairModule : Module("Crosshair", RENDER, "Replaces the vanilla crosshair with a themed dot or cross") {
    private const val GLOW_RADIUS = 2.5f

    private val mode by mode("Mode", "Dot", listOf("Dot", "Cross"))
    private val size by number("Size", 2.5, 1.0, 8.0, 0.5, 1, isVisible = { mode == "Dot" })
    private val glow by boolean("Glow", true, description = "Adds a soft outer glow to the crosshair")
    private val trail by boolean("Trail", false, description = "Draws a fading trail behind the moving crosshair")
    private val trailLifetime by number("Trail Lifetime", 350.0, 100.0, 1500.0, 25.0, 0,
        unit = " ms", description = "Controls how much recent camera movement the trail shows", isVisible = { trail })
    private val trailGlow by boolean("Trail Glow", true, description = "Adds a soft outer glow to the trail",
        isVisible = { trail })
    private val parallax by boolean("Parallax", false, description = "Shifts the crosshair in the direction of camera turns")
    private val motion = CrosshairMotion()

    override fun onDisable() {
        motion.reset()
    }

    fun render(graphics: GuiGraphicsExtractor) {
        val color = M3Theme.current.primary.argb
        val width = graphics.guiWidth()
        val height = graphics.guiHeight()
        if (parallax || trail) {
            val camera = mc.gameRenderer.mainCamera()
            motion.update(camera, width, height, parallax)
            if (trail && camera.isInitialized) {
                val scoping = (camera.entity() as? Player)?.isScoping == true
                val fov = mc.options.fov().get() * if (scoping) 0.1f else 1f
                val projection = CrosshairTrailProjection(
                    camera.getViewRotationMatrix(Matrix4f()), fov * Mth.DEG_TO_RAD,
                    mc.window.width.toFloat() / mc.window.height, width, height
                )
                val trailGlowRadius = if (trailGlow) GLOW_RADIUS * 0.75f else 0f
                motion.renderTrail(graphics, projection, trailLifetime.toLong() * 1_000_000L, color, trailGlowRadius)
            } else {
                motion.clearTrail()
            }
        } else {
            motion.reset()
        }

        val dot = mode == "Dot"
        graphics.guiRenderState.addGuiElement(
            CrosshairRenderState(
                pose = graphics.pose(),
                centerX = width * 0.5f + motion.offsetX,
                centerY = height * 0.5f + motion.offsetY,
                halfSize = if (dot) size.toFloat() * 0.5f else 2.25f,
                halfThickness = if (dot) 0f else 0.5f,
                glowRadius = if (glow) GLOW_RADIUS else 0f,
                color = color,
                scissor = graphics.scissorStack.peek()
            )
        )
    }
}
