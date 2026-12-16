package meow.ancient.module.modules.render

import meow.ancient.client.extensions.RENDER
import meow.ancient.client.extensions.mc
import meow.ancient.module.Module
import net.minecraft.client.Camera
import net.minecraft.client.CameraType
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import kotlin.math.exp
import kotlin.math.sqrt

object SmoothCameraModule : Module(
    name = "SmoothCamera",
    category = RENDER
) {
    private val followDelay by number("Follow Delay", 100.0, 0.0, 400.0, 10.0, 0, "ms")
    private val rotationDelay by number("Rotation Delay", 70.0, 0.0, 300.0, 10.0, 0, "ms")

    private const val MAX_LAG = 4.0
    private var lastTarget = Vec3.ZERO
    private var lastView: CameraType? = null
    private var lastFrame = 0L
    var x = 0.0
        private set
    var y = 0.0
        private set
    var z = 0.0
        private set
    var yaw = 0f
        private set
    var pitch = 0f
        private set

    override fun onDisable() = reset()

    fun reset() {
        lastView = null
    }

    fun update(camera: Camera) {
        val view = mc.options.cameraType
        val now = System.nanoTime()
        val elapsed = (now - lastFrame) / 1_000_000.0
        lastFrame = now
        val target = camera.position()
        val previousTarget = lastTarget
        lastTarget = target
        if (view != lastView || elapsed > 500.0 || target.distanceToSqr(previousTarget) > 64.0) {
            lastView = view
            x = target.x
            y = target.y
            z = target.z
            yaw = camera.yRot()
            pitch = camera.xRot()
            return
        }

        val turn = retention(elapsed, rotationDelay).toFloat()
        yaw = camera.yRot() + Mth.wrapDegrees(yaw - camera.yRot()) * turn
        pitch = camera.xRot() + (pitch - camera.xRot()) * turn

        val distanceSq = target.distanceToSqr(x, y, z)
        val catchUp = 1.0 + distanceSq / (MAX_LAG * MAX_LAG)
        val lag = retention(elapsed * catchUp, followDelay)
        val offset = if (distanceSq * lag * lag > MAX_LAG * MAX_LAG) MAX_LAG / sqrt(distanceSq) else lag
        x = target.x + (x - target.x) * offset
        y = target.y + (y - target.y) * offset
        z = target.z + (z - target.z) * offset
    }

    private fun retention(elapsed: Double, delay: Double) = if (delay == 0.0) 0.0 else exp(-elapsed / delay)
}
