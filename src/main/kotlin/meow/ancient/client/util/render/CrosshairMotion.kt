package meow.ancient.client.util.render

import net.minecraft.client.Camera
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.util.ARGB
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import org.joml.Vector3fc
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt

internal class CrosshairMotion {
    private data class Sample(val direction: Vector3fc, val time: Long)
    private data class Point(val x: Float, val y: Float, val time: Long)

    private val samples = ArrayDeque<Sample>()
    private var cameraEntity: Entity? = null
    private var cameraLevel: Level? = null
    private var screenWidth = 0
    private var screenHeight = 0
    private var yaw = 0f
    private var pitch = 0f
    private var frameTime = 0L
    private var previousFrameTime = 0L
    private var head: Sample? = null
    var offsetX = 0f
        private set
    var offsetY = 0f
        private set

    fun update(camera: Camera, width: Int, height: Int, parallax: Boolean) {
        val now = System.nanoTime()
        val frameNanos = now - frameTime
        val newYaw = camera.yRot()
        val newPitch = camera.xRot()
        val entity = camera.entity()
        val level = entity?.level()
        if (frameTime == 0L || frameNanos > 250_000_000L || cameraEntity !== entity || cameraLevel !== level
            || width != screenWidth || height != screenHeight
        ) {
            reset()
            cameraEntity = entity
            cameraLevel = level
            screenWidth = width
            screenHeight = height
            frameTime = now
            yaw = newYaw
            pitch = newPitch
            previousFrameTime = now
            return
        }
        if (frameNanos <= 0L) return

        val pixelsPerDegree = height * 0.012f
        val dx = Mth.wrapDegrees(newYaw - yaw) * pixelsPerDegree *
            cos(Math.toRadians((pitch + newPitch) * 0.5)).toFloat()
        val dy = (newPitch - pitch) * pixelsPerDegree
        yaw = newYaw
        pitch = newPitch
        previousFrameTime = frameTime
        frameTime = now

        val seconds = frameNanos / 1_000_000_000f
        if (parallax) {
            val velocityX = dx / seconds
            val velocityY = dy / seconds
            val speed = hypot(velocityX, velocityY)
            val gain = 5f * (speed / (speed + 160f)) / (speed + 80f)
            val smoothing = 1f - exp(-seconds / 0.055f)
            offsetX += (velocityX * gain - offsetX) * smoothing
            offsetY += (velocityY * gain - offsetY) * smoothing
        } else {
            offsetX = 0f
            offsetY = 0f
        }
    }

    fun renderTrail(
        graphics: GuiGraphicsExtractor,
        projection: CrosshairTrailProjection,
        lifetime: Long,
        color: Int,
        glowRadius: Float
    ) {
        val cutoff = frameTime - lifetime
        val former = head
        val centerX = screenWidth * 0.5f + offsetX
        val centerY = screenHeight * 0.5f + offsetY
        val projectedHead = former?.let { projection.project(it.direction) }
        val moved = projectedHead == null || hypot(projectedHead.x - centerX, projectedHead.y - centerY) >= 0.25f
        val current = if (moved) Sample(projection.direction(centerX, centerY), frameTime) else former
        head = current
        if (former == null) return

        if (former.time <= cutoff) samples.clear()
        if (moved) {
            if (samples.isEmpty()) samples.addLast(former.copy(time = previousFrameTime))
            val last = samples.last()
            val projectedLast = projection.project(last.direction)
            if (current.time - last.time >= 4_000_000L &&
                (projectedLast == null || hypot(projectedLast.x - centerX, projectedLast.y - centerY) >= 1.25f)
            ) {
                samples.addLast(current)
            }
        }
        while (samples.size > 1 && samples[1].time <= cutoff) samples.removeFirst()

        // A sample behind the camera ends the current strip instead of wrapping across the screen.
        val path = ArrayList<Point>(samples.size + 1)
        for (sample in samples) {
            val screen = projection.project(sample.direction)
            if (screen == null) {
                drawPath(graphics, path, cutoff, lifetime, color, glowRadius)
                path.clear()
            } else {
                path.add(Point(screen.x, screen.y, sample.time))
            }
        }
        val last = path.lastOrNull() ?: return
        if (hypot(centerX - last.x, centerY - last.y) >= 0.25f) path.add(Point(centerX, centerY, current.time))
        drawPath(graphics, path, cutoff, lifetime, color, glowRadius)
    }

    private fun drawPath(graphics: GuiGraphicsExtractor, path: MutableList<Point>, cutoff: Long,
                         lifetime: Long, color: Int, glowRadius: Float) {
        if (path.size < 2 || path.last().time <= cutoff) return

        val first = path[0]
        val second = path[1]
        if (first.time < cutoff) {
            val fraction = (cutoff - first.time).toFloat() / (second.time - first.time)
            path[0] = interpolate(first, second, fraction)
        }
        val curve = smooth(smooth(path))
        var previous = curve.first()
        var distanceFromTail = 0f
        val vertices = curve.map { point ->
            distanceFromTail += hypot(point.x - previous.x, point.y - previous.y)
            previous = point
            CrosshairTrailRenderState.Point(
                point.x,
                point.y,
                fade(color, point.time, lifetime, (distanceFromTail / 4f).coerceAtMost(1f))
            )
        }
        graphics.guiRenderState.addGuiElement(
            CrosshairTrailRenderState(graphics.pose(), vertices, glowRadius, graphics.scissorStack.peek())
        )
    }

    // Chaikin corner cutting, with the trail's endpoints fixed.
    private fun smooth(path: List<Point>): List<Point> {
        if (path.size < 3) return path
        return buildList(path.size * 2) {
            add(path.first())
            for (index in 1 until path.size) {
                add(interpolate(path[index - 1], path[index], 0.25f))
                add(interpolate(path[index - 1], path[index], 0.75f))
            }
            add(path.last())
        }
    }

    private fun interpolate(start: Point, end: Point, fraction: Float) = Point(
        Mth.lerp(fraction, start.x, end.x),
        Mth.lerp(fraction, start.y, end.y),
        start.time + ((end.time - start.time) * fraction).toLong()
    )

    private fun fade(color: Int, time: Long, lifetime: Long, tailFade: Float): Int {
        val remaining = (1f - (frameTime - time).toFloat() / lifetime).coerceIn(0f, 1f)
        val eased = remaining * remaining * (3f - 2f * remaining)
        return ARGB.color((ARGB.alpha(color) * 0.62f * eased * tailFade).roundToInt(), color)
    }

    fun clearTrail() {
        samples.clear()
        head = null
    }

    fun reset() {
        clearTrail()
        cameraEntity = null
        cameraLevel = null
        frameTime = 0L
        offsetX = 0f
        offsetY = 0f
    }
}
