package meow.ancient.client.util.gps

import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.hud.HudTag
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.render.ProjectionUtil
import meow.ancient.module.modules.render.WaypointsModule
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.math.abs
import kotlin.math.hypot

internal object WaypointRenderer {
    private val card = HudTag()
    private class Label(var x: Float = 0f, var y: Float = 0f, var width: Float = 0f)
    private val labels = ArrayList<Label>()

    fun render(graphics: GuiGraphicsExtractor, partialTicks: Float) {
        if (mc.gui.hud.isHidden) return
        val player = mc.player ?: return
        val points = Waypoints.points
        if (points.isEmpty()) return
        val dimension = Waypoints.dimension ?: return
        val width = graphics.guiWidth().toFloat()
        val height = graphics.guiHeight().toFloat()
        val scale = WaypointsModule.size.toFloat()
        val palette = M3Theme.current
        val origin = player.getPosition(partialTicks)
        var count = 0
        for (point in points) {
            val factor = Waypoints.scale(point.dimension, dimension) ?: continue
            val x = point.x * factor
            val z = point.z * factor
            val screen = ProjectionUtil.worldToScreen(x, point.y + 1.0, z) ?: continue
            if (screen.x !in 0f..width || screen.y !in 0f..height) continue
            val distance = hypot(x - origin.x, z - origin.z).toInt()
            val source = when (factor) {
                1.0 -> null
                8.0 -> "[N]"
                else -> "[O]"
            }
            card.layout(scale, point.name, source, "${distance}m", width)
            val left = screen.x - card.width * 0.5f
            var y = screen.y - card.height
            val step = card.height + 2f * scale
            val shift = if (screen.y < height * 0.5f) step else -step
            while (overlaps(count, left, y, step)) y += shift
            if (y + card.height <= 0f || y >= height) continue
            if (count == labels.size) labels.add(Label())
            val label = labels[count++]
            label.x = left
            label.y = y
            label.width = card.width
            card.draw(graphics, left, y, palette.onSurface, palette.primary)
        }
    }

    private fun overlaps(count: Int, left: Float, y: Float, step: Float): Boolean {
        for (i in 0 until count) {
            val other = labels[i]
            if (left < other.x + other.width && left + card.width > other.x && abs(y - other.y) < step) return true
        }
        return false
    }
}
