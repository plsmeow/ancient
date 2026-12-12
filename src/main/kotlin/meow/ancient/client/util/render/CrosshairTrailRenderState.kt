package meow.ancient.client.util.render

import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc
import kotlin.math.abs
import kotlin.math.hypot

internal class CrosshairTrailRenderState(
    pose: Matrix3x2fc,
    points: List<Point>,
    private val glowRadius: Float,
    private val scissor: ScreenRectangle?
) : GuiElementRenderState {
    data class Point(val x: Float, val y: Float, val color: Int)

    private data class Normal(val x: Float, val y: Float)
    private data class Edge(val point: Point, val dx: Float, val dy: Float)

    private val pose = Matrix3x2f(pose)
    private val halfWidth = 0.5f
    private val extent = halfWidth + glowRadius + 1f
    private val edges = makeEdges(points)
    private val bounds = if (edges.size < 2) null else VulkanQuadRenderState.computeBounds(
        this.pose,
        edges.minOf { it.point.x - abs(it.dx) },
        edges.minOf { it.point.y - abs(it.dy) },
        edges.maxOf { it.point.x + abs(it.dx) },
        edges.maxOf { it.point.y + abs(it.dy) },
        scissor
    )

    private fun makeEdges(path: List<Point>): List<Edge> {
        val points = buildList<Point>(path.size) {
            for (point in path) {
                val previous = lastOrNull()
                if (previous == null || hypot(point.x - previous.x, point.y - previous.y) > 0.001f) {
                    add(point)
                }
            }
        }
        if (points.size < 2) return emptyList()

        val normals = List(points.lastIndex) { index ->
            val dx = points[index + 1].x - points[index].x
            val dy = points[index + 1].y - points[index].y
            val length = hypot(dx, dy)
            Normal(-dy / length, dx / length)
        }
        return points.mapIndexed { index, point ->
            val incoming = normals[(index - 1).coerceAtLeast(0)]
            val outgoing = normals[index.coerceAtMost(normals.lastIndex)]
            val x = incoming.x + outgoing.x
            val y = incoming.y + outgoing.y
            val length = hypot(x, y)
            if (length < 0.01f) {
                Edge(point, outgoing.x * extent, outgoing.y * extent)
            } else {
                val scale = extent / (0.5f * length).coerceAtLeast(0.67f)
                Edge(point, x / length * scale, y / length * scale)
            }
        }
    }

    override fun buildVertices(consumer: VertexConsumer) {
        for (index in 1 until edges.size) {
            val start = edges[index - 1]
            val end = edges[index]
            vertex(consumer, start, -1f)
            vertex(consumer, start, 1f)
            vertex(consumer, end, 1f)
            vertex(consumer, end, -1f)
        }
    }

    private fun vertex(consumer: VertexConsumer, edge: Edge, side: Float) {
        val point = edge.point
        consumer.addVertexWith2DPose(pose, point.x + edge.dx * side, point.y + edge.dy * side)
            .setColor(point.color)
            .setUv(0f, extent * side)
            .setUv3(0f, -halfWidth)
            .setLineWidth(glowRadius)
    }

    override fun pipeline() = VulkanShapePipelines.CROSSHAIR
    override fun textureSetup(): TextureSetup = TextureSetup.noTexture()
    override fun scissorArea(): ScreenRectangle? = scissor
    override fun bounds(): ScreenRectangle? = bounds
}
