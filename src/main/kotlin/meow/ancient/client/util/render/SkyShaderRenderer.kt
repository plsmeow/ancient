package meow.ancient.client.util.render

import com.mojang.blaze3d.pipeline.RenderPipeline
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.buffers.GpuBuffer
import com.mojang.renderpearl.api.commands.RenderPass
import com.mojang.renderpearl.api.pipeline.BindGroupLayout
import com.mojang.renderpearl.api.pipeline.ColorTargetState
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology
import com.mojang.renderpearl.api.pipeline.UniformType
import meow.ancient.client.extensions.mc
import meow.ancient.module.modules.render.SkyShadersModule
import net.minecraft.client.renderer.RenderPassLayouts
import net.minecraft.resources.Identifier
import org.joml.Matrix4f
import org.lwjgl.system.MemoryStack
import java.util.function.Supplier

object SkyShaderRenderer {
    val styles = listOf("Rainbow", "Rose", "Aurora", "Nebula", "Sunset", "Prism", "Eclipse", "Ocean", "Embers", "Vortex")
    private const val SIZE = 80
    private val label = Supplier { "Ancient Sky Shaders" }
    private val pipeline by lazy {
        RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("ancient", "pipeline/sky"))
            .withVertexShader(Identifier.fromNamespaceAndPath("ancient", "core/kawase"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("ancient", "core/sky"))
            .withBindGroupLayout(BindGroupLayout.builder().withUniform("SkyConfig", UniformType.UNIFORM_BUFFER).build())
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withCull(false)
            .build()
    }
    private val inverseViewProjection = Matrix4f()
    private var uniform: GpuBuffer? = null
    private var lastFrame = 0L
    private var time = 0.0

    fun prepare() {
        val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
        inverseViewProjection.set(camera.projectionMatrix).mul(camera.viewRotationMatrix).invert()
        upload(SkyShadersModule.styleIndex, SkyShadersModule.speed, SkyShadersModule.scale, SkyShadersModule.brightness)
    }

    fun renderMenu(style: Int): Boolean {
        val target = mc.gameRenderer.mainRenderTarget()
        val view = target.colorTextureView ?: return false
        val aspect = target.width.toFloat() / target.height
        inverseViewProjection.translation(0f, 0.32f, 1f).scale(aspect * 0.65f, -0.65f, 1f)
        upload(style, 0.8, 1.15, 0.85)
        RenderSystem.getDevice().createCommandEncoder()
            .createRenderPass(label, RenderPassLayouts.COLOR_ONLY, view).use { render(it) }
        return true
    }

    private fun upload(style: Int, speed: Double, scale: Double, brightness: Double) {
        val now = System.nanoTime()
        if (lastFrame != 0L) time += ((now - lastFrame) * 1e-9).coerceAtMost(0.1) * speed
        lastFrame = now
        val device = RenderSystem.getDevice()
        val buffer = uniform ?: device.createBuffer(label, GpuBuffer.USAGE_UNIFORM or GpuBuffer.USAGE_COPY_DST, SIZE.toLong())
            .also { uniform = it }
        val slice = buffer.slice()
        val encoder = device.createCommandEncoder()
        MemoryStack.stackPush().use { stack ->
            val data = stack.malloc(SIZE)
            inverseViewProjection.get(0, data)
            data.putFloat(64, time.toFloat())
            data.putFloat(68, style.toFloat())
            data.putFloat(72, scale.toFloat())
            data.putFloat(76, brightness.toFloat())
            encoder.writeToBuffer(slice, data)
        }
    }

    fun render(pass: RenderPass) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()))
        pass.setUniform("SkyConfig", uniform!!)
        pass.draw(3, 1, 0, 0)
    }

    fun close() {
        uniform?.close()
        uniform = null
        lastFrame = 0L
    }
}
