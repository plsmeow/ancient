package meow.ancient.client.util.render

import org.joml.Matrix4f
import org.joml.Matrix4fc
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector3fc
import org.joml.Vector4f

internal class CrosshairTrailProjection(
    viewRotation: Matrix4fc,
    fovRadians: Float,
    aspectRatio: Float,
    private val width: Int,
    private val height: Int
) {
    private val viewProjection = Matrix4f().perspective(fovRadians, aspectRatio, 0.05f, 1f).mul(viewRotation)

    fun direction(screenX: Float, screenY: Float): Vector3f {
        val x = 2f * screenX / width - 1f
        val y = 1f - 2f * screenY / height
        return Matrix4f(viewProjection).invert().transformProject(x, y, 0f, Vector3f()).normalize()
    }

    fun project(direction: Vector3fc): Vector2f? {
        val clip = viewProjection.transform(Vector4f(direction, 0f))
        if (clip.w <= 0.0001f) return null

        val x = clip.x / clip.w
        val y = clip.y / clip.w
        if (!x.isFinite() || !y.isFinite()) return null
        return Vector2f((x + 1f) * width * 0.5f, (1f - y) * height * 0.5f)
    }
}
