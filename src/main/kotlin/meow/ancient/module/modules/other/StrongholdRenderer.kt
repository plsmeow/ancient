package meow.ancient.module.modules.other

import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.hud.HUD_CARD_RADIUS
import meow.ancient.client.gui.hud.HudTag
import meow.ancient.client.gui.hud.hudBackgroundColor
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.gps.GpsRenderer
import meow.ancient.client.util.render.ProjectionUtil
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.engine.controls.ClientRenderPipeline
import meow.ancient.client.util.render.engine.controls.MatrixControl
import meow.ancient.client.util.render.font.Fonts
import meow.ancient.module.modules.render.HudModule
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.core.Direction
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.resources.Identifier
import net.minecraft.util.Mth
import net.minecraft.world.entity.projectile.EyeOfEnder
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.EndPortalFrameBlock
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

internal object StrongholdRenderer {
    private val arrow = Identifier.fromNamespaceAndPath("ancient", "images/triangle.png")
    private val status = HudTag()
    private val eyeLabel = HudTag()

    fun eye(eye: EyeOfEnder) {
        val color = M3Theme.current.primary
        val box = eye.boundingBox.inflate(0.08)
        Gizmos.cuboid(box, GizmoStyle.strokeAndFill(color.argb, 1.5f, color.alpha(26).argb)).setAlwaysOnTop()
    }

    fun eyeTag(eye: EyeOfEnder, partialTicks: Float) {
        val graphics = RenderUtils.currentGraphics ?: return
        val player = mc.player ?: return
        val pos = eye.getPosition(partialTicks)
        val screen = ProjectionUtil.worldToScreen(pos.add(0.0, 0.45, 0.0)) ?: return
        val width = graphics.guiWidth().toFloat()
        if (screen.x !in 0f..width || screen.y !in 0f..graphics.guiHeight().toFloat()) return
        val scale = HudModule.scale.toFloat()
        val distance = pos.distanceTo(player.getEyePosition(partialTicks)).roundToInt()
        eyeLabel.layout(scale, "Око Края", null, "$distance м", width)
        val x = (screen.x - eyeLabel.width / 2).coerceIn(0f, width - eyeLabel.width)
        val y = (screen.y - eyeLabel.height - 2f * scale).coerceAtLeast(0f)
        val palette = M3Theme.current
        eyeLabel.draw(graphics, x, y, palette.onSurface, palette.primary)
    }

    fun overlay(partialTicks: Float, portal: StrongholdPortal?, best: StrongholdCandidate?, samples: Int, calculating: Boolean) {
        val graphics = RenderUtils.currentGraphics ?: return
        val player = mc.player ?: return
        val palette = M3Theme.current
        val scale = HudModule.scale.toFloat()
        val centerX = graphics.guiWidth() * 0.5f
        val top = if (GpsRenderer.enabled) 62f else 7f
        if (portal == null && best == null) {
            if (samples == 0) return
            val message = if (calculating) "Расчёт…" else "Замеры не сходятся · повтори бросок в стороне"
            status.layout(scale, "Крепость", null, message, centerX * 2 - 8f)
            status.draw(graphics, centerX - status.width / 2, top, palette.onSurface, palette.primary)
            return
        }

        val origin = player.getPosition(partialTicks)
        val target: Vec3
        val title: String
        val detail: String
        if (portal != null) {
            target = portal.center
            val pos = portal.position
            title = when {
                portal.active -> "Портал Края · открыт"
                portal.complete -> "Портал Края · ${portal.eyes}/12"
                else -> "Рамки портала"
            }
            detail = "X ${pos.x}   Y ${pos.y}   Z ${pos.z}"
        } else {
            best ?: return
            target = Vec3(best.blockX.toDouble(), origin.y, best.blockZ.toDouble())
            title = if (samples == 1) "Крепость · первый замер" else "Крепость · прогноз"
            detail = "X ${best.blockX}   Z ${best.blockZ}   ·   Замеры: $samples"
        }
        val distance = "${origin.distanceTo(target).roundToInt()} м"
        val color = if (portal?.complete == true) palette.tertiary else palette.primary
        val matrix = MatrixControl.matrix4fStack
        val font = Fonts.google_sans_medium
        val size = 8f * scale
        val small = 7f * scale
        val distanceWidth = font.width(distance, size)
        val textWidth = maxOf(font.width(title, size) + 10f * scale + distanceWidth, font.width(detail, small))
        val width = textWidth + 34f * scale
        val x = centerX - width * 0.5f
        val textX = x + 28f * scale
        graphics.nextStratum()
        RenderUtils.hudBackground(matrix, x, top, width, 26f * scale, hudBackgroundColor, HUD_CARD_RADIUS * scale,
            0.55f * scale, palette.outlineVariant.alpha(95))
        graphics.nextStratum()
        RenderUtils.roundedRect(matrix, x + 4f * scale, top + 4f * scale, 18f * scale, 18f * scale,
            color.alpha(36), 9f * scale, ClientRenderPipeline.HUD_RECT)
        val yaw = Mth.rotLerp(partialTicks, player.yRotO, player.yRot)
        val angle = atan2(target.z - origin.z, target.x - origin.x) - Math.toRadians(90.0 + yaw)
        val pose = graphics.pose()
        pose.pushMatrix()
        pose.translate(x + 13f * scale, top + 13f * scale)
        pose.rotate(angle.toFloat())
        pose.scale(scale, scale)
        graphics.blit(RenderPipelines.GUI_TEXTURED, arrow, -6, -6, 0f, 0f, 12, 12, 12, 12, color.argb)
        pose.popMatrix()
        val pipeline = ClientRenderPipeline.HUD_TEXT
        font.drawString(matrix, title, textX, top + 4f * scale, size, palette.onSurface, pipeline = pipeline)
        font.drawString(matrix, distance, textX + textWidth - distanceWidth, top + 4f * scale, size, color, pipeline = pipeline)
        font.drawString(matrix, detail, textX, top + 14f * scale, small, palette.onSurfaceVariant, pipeline = pipeline)
    }

    fun portal(portal: StrongholdPortal) {
        val palette = M3Theme.current
        val empty = GizmoStyle.strokeAndFill(palette.primary.argb, 1.5f, palette.primary.alpha(44).argb)
        val filled = GizmoStyle.strokeAndFill(palette.tertiary.argb, 1.5f, palette.tertiary.alpha(100).argb)
        val surface = GizmoStyle.fill(palette.tertiary.alpha(70).argb)
        for ((pos, state) in portal.blocks) {
            if (state.block == Blocks.END_PORTAL) {
                Gizmos.cuboid(AABB(pos).setMaxY(pos.y + 0.75), surface).setAlwaysOnTop()
            } else {
                val hasEye = state.getValue(EndPortalFrameBlock.HAS_EYE)
                val box = AABB(pos).setMaxY(pos.y + if (hasEye) 1.0 else 0.8125)
                Gizmos.cuboid(box, if (hasEye) filled else empty).setAlwaysOnTop()
            }
        }
        Gizmos.arrow(portal.center.add(0.0, 3.0, 0.0), portal.center.add(0.0, 0.6, 0.0), palette.tertiary.argb, 2f).setAlwaysOnTop()
    }

    fun prediction(samples: List<EyeBearing>, candidates: List<StrongholdCandidate>, rays: Boolean, bestChunk: Boolean, topChunks: Boolean) {
        val last = samples.lastOrNull() ?: return
        val palette = M3Theme.current
        val best = candidates.firstOrNull()
        if (rays) for (ray in samples) {
            val length = if (best == null) 2048.0 else hypot(best.blockX - ray.origin.x, best.blockZ - ray.origin.z)
            val end = ray.origin.add(ray.dx * length, 0.0, ray.dz * length)
            val color = if (ray === last) palette.primary else palette.secondary.alpha(130)
            Gizmos.point(ray.origin, color.argb, 5f).setAlwaysOnTop()
            Gizmos.line(ray.origin, end, color.argb, 1.25f).setAlwaysOnTop()
        }
        candidates.forEachIndexed { index, candidate ->
            val primary = index == 0
            if (if (primary) !bestChunk else !topChunks) return@forEachIndexed
            val color = if (primary) palette.primary else palette.tertiary.alpha(145)
            val start = Vec3(candidate.blockX.toDouble(), last.origin.y, candidate.blockZ.toDouble())
            val style = GizmoStyle.strokeAndFill(color.argb, if (primary) 2f else 1f, color.alpha(if (primary) 36 else 12).argb)
            Gizmos.rect(start, start.add(16.0, 0.0, 16.0), Direction.UP, style).setAlwaysOnTop()
            if (primary) {
                Gizmos.line(start, start.add(0.0, 8.0, 0.0), color.argb, 2f).setAlwaysOnTop()
                Gizmos.circle(start, 1.5f, GizmoStyle.stroke(color.argb, 2f)).setAlwaysOnTop()
            }
        }
    }
}
