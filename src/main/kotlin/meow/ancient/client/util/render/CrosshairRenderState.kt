package meow.ancient.client.util.render

import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc

internal class CrosshairRenderState(
    pose: Matrix3x2fc,
    private val centerX: Float,
    private val centerY: Float,
    private val halfSize: Float,
    private val halfThickness: Float,
    private val glowRadius: Float,
    private val color: Int,
    private val scissor: ScreenRectangle?
) : GuiElementRenderState {
    private val pose = Matrix3x2f(pose)
    private val extent = halfSize + glowRadius + 1f
    private val bounds = VulkanQuadRenderState.computeBounds(
        this.pose, centerX - extent, centerY - extent, centerX + extent, centerY + extent, scissor
    )

    override fun buildVertices(consumer: VertexConsumer) {
        vertex(consumer, -extent, -extent)
        vertex(consumer, -extent, extent)
        vertex(consumer, extent, extent)
        vertex(consumer, extent, -extent)
    }

    private fun vertex(consumer: VertexConsumer, x: Float, y: Float) {
        consumer.addVertexWith2DPose(pose, centerX + x, centerY + y)
            .setColor(color)
            .setUv(x, y)
            .setUv3(halfSize, halfThickness)
            .setLineWidth(glowRadius)
    }

    override fun pipeline() = VulkanShapePipelines.CROSSHAIR
    override fun textureSetup(): TextureSetup = TextureSetup.noTexture()
    override fun scissorArea(): ScreenRectangle? = scissor
    override fun bounds(): ScreenRectangle? = bounds
}
