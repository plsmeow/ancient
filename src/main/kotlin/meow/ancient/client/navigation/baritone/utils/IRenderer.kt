/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package meow.ancient.client.navigation.baritone.utils

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.renderpearl.api.pipeline.BlendFunction
import com.mojang.renderpearl.api.pipeline.ColorTargetState
import com.mojang.renderpearl.api.pipeline.CompareOp
import com.mojang.renderpearl.api.pipeline.DepthStencilState
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.other.color.Color4b
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.Settings
import meow.ancient.client.navigation.baritone.api.event.events.RenderEvent
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.blockentity.BeaconRenderer
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.gizmos.GizmoProperties
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.resources.Identifier
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.awt.Color

object IRenderer {
    val settings: Settings get() = BaritoneAPI.getSettings()

    private val topBeacon = RenderType.create(
        "ancient_baritone_beacon",
        RenderSetup.builder(
            RenderPipeline.builder(RenderPipelines.BEACON_BEAM_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath("ancient", "pipeline/baritone_beacon"))
                .withColorTargetState(ColorTargetState(BlendFunction.TRANSLUCENT))
                .withDepthStencilState(DepthStencilState(CompareOp.ALWAYS_PASS, false))
                .build()
        ).withTexture("Sampler0", BeaconRenderer.BEAM_LOCATION).sortOnUpload().createRenderSetup()
    )
    private var renderContext: LevelRenderContext? = null

    internal fun init() {
        RenderPipelines.register(topBeacon.pipeline())
    }

    internal fun renderPass(context: LevelRenderContext, baritone: IBaritone) {
        val camera = context.levelState().cameraRenderState
        val stack = PoseStack()
        stack.mulPose(camera.viewRotationMatrix)
        renderContext = context
        try {
            val screen = baritone.getPlayerContext().minecraft().gui.screen()
            if (screen is GuiClick) screen.onRender(camera, baritone.getPlayerContext().player())
            baritone.getGameEventHandler().onRenderPass(RenderEvent(camera.cameraEntityPartialTicks, stack, camera.projectionMatrix))
        } finally {
            renderContext = null
        }
    }

    internal fun beacon(x: Int, minY: Int, z: Int, height: Int, time: Float, color: Color, ignoreDepth: Boolean) {
        val context = checkNotNull(renderContext)
        val origin = context.levelState().cameraRenderState.pos
        val stack = PoseStack()
        stack.translate(x - origin.x, minY - origin.y, z - origin.z)
        val collector = context.submitNodeCollector()
        val sink = if (ignoreDepth) object : SubmitNodeCollector by collector {
            override fun submitCustomGeometry(stack: PoseStack, type: RenderType, renderer: SubmitNodeCollector.CustomGeometryRenderer) {
                collector.submitCustomGeometry(stack, topBeacon, renderer)
            }
        } else collector
        BeaconRenderer.submitBeaconBeam(stack, sink, BeaconRenderer.BEAM_LOCATION, 1f, time, 0, height, color.rgb,
            BeaconRenderer.SOLID_BEAM_RADIUS, BeaconRenderer.BEAM_GLOW_RADIUS)
    }

    internal fun themedColor(setting: Settings.Setting<Color>, fallback: Color4b): Color =
        if (setting.value === setting.defaultValue) fallback.toAwtColor() else setting.value

    internal fun argb(color: Color, alpha: Float = 0.4f): Int =
        (color.rgb and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255f).toInt() shl 24)

    internal fun argb(color: Color, alpha: Int): Int =
        (color.rgb and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    internal fun blockStyle(color: Color, width: Float, strokeAlpha: Int = 220, fillAlpha: Int = 55): GizmoStyle =
        GizmoStyle.strokeAndFill(argb(color, strokeAlpha), width, argb(color, fillAlpha))

    internal fun line(start: Vec3, end: Vec3, color: Int, width: Float, ignoreDepth: Boolean) {
        if (start == end || color ushr 24 == 0) return
        val line = Gizmos.line(start, end, color, width)
        if (ignoreDepth) line.setAlwaysOnTop()
    }

    internal fun box(bounds: AABB, style: GizmoStyle, ignoreDepth: Boolean) {
        val box = Gizmos.cuboid(bounds, style)
        if (ignoreDepth) box.setAlwaysOnTop()
    }
    class LineBatch internal constructor(internal val color: Int) {
        internal val lines = ArrayList<GizmoProperties>()
    }

    @JvmStatic
    @JvmOverloads
    fun startLines(color: Color, alpha: Float = 0.4f): LineBatch = LineBatch(argb(color, alpha))

    @JvmStatic
    @Suppress("UNUSED_PARAMETER")
    fun emitLine(batch: LineBatch, stack: PoseStack, start: Vec3, end: Vec3, lineWidth: Float) {
        if (start != end && batch.color ushr 24 != 0) batch.lines.add(Gizmos.line(start, end, batch.color, lineWidth))
    }

    @JvmStatic
    fun endLines(batch: LineBatch, ignoreDepth: Boolean) {
        if (ignoreDepth) for (line in batch.lines) line.setAlwaysOnTop()
    }
}
