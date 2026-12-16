package meow.ancient.client.util.render

import com.mojang.blaze3d.pipeline.RenderTarget
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.buffers.GpuBuffer
import com.mojang.renderpearl.api.pipeline.BindGroupLayout
import com.mojang.renderpearl.api.pipeline.ColorTargetState
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import com.mojang.renderpearl.api.pipeline.UniformType
import meow.ancient.client.extensions.mc
import meow.ancient.module.modules.render.SkyShadersModule
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import org.joml.Matrix4f
import org.lwjgl.system.MemoryStack
import java.util.Optional
import java.util.function.Supplier

object SkyShaderRenderer {
    private const val SIZE = 80
    private val label = Supplier { "Ancient Sky Shaders" }
    private val pipeline by lazy {
        RenderPipelines.register(
            RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath("ancient", "pipeline/sky"))
                .withVertexShader(Identifier.fromNamespaceAndPath("ancient", "core/kawase"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("ancient", "core/sky"))
                .withBindGroupLayout(BindGroupLayout.builder().withUniform("SkyConfig", UniformType.UNIFORM_BUFFER).build())
                .withColorTargetState(ColorTargetState.DEFAULT)
                .withCull(false)
                .build()
        )
    }
    private val inverseViewProjection = Matrix4f()
    private var uniform: GpuBuffer? = null
    private var lastFrame = 0L
    private var time = 0.0

    fun render(target: RenderTarget): Boolean {
        val color = target.colorTextureView ?: return false
        val camera = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState
        inverseViewProjection.set(camera.projectionMatrix).mul(camera.viewRotationMatrix).invert()
        val now = System.nanoTime()
        if (lastFrame != 0L) time += ((now - lastFrame) * 1e-9).coerceAtMost(0.1) * SkyShadersModule.speed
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
            data.putFloat(68, SkyShadersModule.styleIndex.toFloat())
            data.putFloat(72, SkyShadersModule.scale.toFloat())
            data.putFloat(76, SkyShadersModule.brightness.toFloat())
            encoder.writeToBuffer(slice, data)
        }
        val compiled = RenderSystem.getCompiledPipeline(pipeline)
        encoder.createRenderPass(label, color, Optional.empty()).use { pass ->
            pass.setPipeline(compiled)
            RenderSystem.bindDefaultUniforms(pass)
            pass.setUniform("SkyConfig", slice)
            pass.draw(3, 1, 0, 0)
        }
        return true
    }

    fun close() {
        uniform?.close()
        uniform = null
        lastFrame = 0L
    }
}
