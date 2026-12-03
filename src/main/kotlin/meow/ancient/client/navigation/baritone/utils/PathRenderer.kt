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
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.navigation.baritone.api.event.events.RenderEvent
import meow.ancient.client.navigation.baritone.api.pathing.goals.*
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import meow.ancient.client.navigation.baritone.api.utils.interfaces.IGoalRenderPos
import meow.ancient.client.navigation.baritone.behavior.PathingBehavior
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.util.Mth
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.awt.Color

/**
 * @author Brady
 * @since 8/9/2018
 */
object PathRenderer {
    private val settings get() = IRenderer.settings

    @JvmStatic
    fun render(event: RenderEvent, behavior: PathingBehavior) {
        val ctx = behavior.ctx
        val theme = M3Theme.current
        val partialTicks = event.getPartialTicks()
        val goalColor = IRenderer.themedColor(settings.colorGoalBox, theme.primary)
        behavior.getGoal()?.let { goal ->
            if (settings.renderGoal.value) drawGoal(event.getModelViewStack(), ctx, goal, partialTicks, goalColor)
        }
        behavior.baritone.getFlyProcess().render(partialTicks)
        if (!settings.renderPath.value) return

        val current = behavior.getCurrent()
        val next = behavior.getNext()
        var blockStates: BlockStateInterface? = null
        fun drawSelections(positions: Collection<BlockPos>, color: Color) {
            if (positions.isEmpty()) return
            val lookup = blockStates ?: BlockStateInterface(ctx).also { blockStates = it }
            val world = ctx.world()
            val style = IRenderer.blockStyle(color, settings.goalRenderLineWidthPixels.value)
            val ignoreDepth = settings.renderSelectionBoxesIgnoreDepth.value
            for (pos in positions) drawBlockOutline(world, pos, lookup.get0(pos), style, ignoreDepth)
        }
        if (current != null && settings.renderSelectionBoxes.value) {
            drawSelections(current.toBreak(), IRenderer.themedColor(settings.colorBlocksToBreak, theme.error))
            drawSelections(current.toPlace(), IRenderer.themedColor(settings.colorBlocksToPlace, theme.tertiary))
            drawSelections(current.toWalkInto(), IRenderer.themedColor(settings.colorBlocksToWalkInto, theme.secondary))
        }
        val fade = settings.fadePath.value
        val stack = event.getModelViewStack()
        val lineMode = settings.renderPathAsLine.value
        val yOffset = if (lineMode) 0.2 else 0.5
        val currentColor = IRenderer.themedColor(settings.colorCurrentPath, theme.primary)
        if (current != null) {
            val positions = current.getPath().positions()
            if (lineMode && positions.isNotEmpty()) {
                val startIndex = current.getPosition().coerceIn(0, positions.size - 1)
                val playerPos = ctx.player().getPosition(partialTicks).add(0.0, yOffset, 0.0)
                val firstNode = positions[startIndex]
                IRenderer.line(
                    playerPos,
                    Vec3(firstNode.x + 0.5, firstNode.y + yOffset, firstNode.z + 0.5),
                    IRenderer.argb(currentColor, 230),
                    settings.pathRenderLineWidthPixels.value,
                    settings.renderPathIgnoreDepth.value
                )
                drawPath(stack, positions, startIndex, currentColor, fade, 10, 20, 0.5, yOffset)
            } else {
                drawPath(stack, positions, maxOf(current.getPosition() - 3, 0), currentColor, fade, 10, 20, 0.5, yOffset)
            }
        }
        if (next != null) {
            drawPath(stack, next.getPath().positions(), 0, IRenderer.themedColor(settings.colorNextPath, theme.secondary), fade, 10, 20, 0.5, yOffset)
        }
        behavior.getInProgress().ifPresent { running ->
            running.bestPathSoFar().ifPresent { path ->
                drawPath(stack, path.positions(), 0, IRenderer.themedColor(settings.colorBestPathSoFar, theme.tertiary), fade, 10, 20, 0.5, yOffset)
            }
            running.pathToMostRecentNodeConsidered().ifPresent { path ->
                val color = IRenderer.themedColor(settings.colorMostRecentConsidered, theme.onSurfaceVariant)
                drawPath(stack, path.positions(), 0, color, fade, 10, 20, 0.5, yOffset)
                val world = ctx.world()
                val pos = path.getDest()
                val lookup = blockStates ?: BlockStateInterface(ctx)
                drawBlockOutline(world, pos, lookup.get0(pos), IRenderer.blockStyle(color, settings.goalRenderLineWidthPixels.value), settings.renderSelectionBoxesIgnoreDepth.value)
            }
        }
    }

    @JvmStatic
    @JvmOverloads
    @Suppress("UNUSED_PARAMETER")
    fun drawPath(stack: PoseStack, positions: List<BetterBlockPos>, startIndex: Int, color: Color, fadeOut: Boolean, fadeStart0: Int, fadeEnd0: Int, offset: Double = 0.5, yOffset: Double = offset) {
        val fadeStart = fadeStart0 + startIndex
        val fadeEnd = fadeEnd0 + startIndex
        val standUp = !settings.renderPathAsLine.value
        val width = settings.pathRenderLineWidthPixels.value
        val ignoreDepth = settings.renderPathIgnoreDepth.value
        val baseColor = IRenderer.argb(color, 230)
        var i = startIndex
        while (i < positions.size - 1 && (!fadeOut || i <= fadeEnd)) {
            val start = positions[i]
            var next = i + 1
            var end = positions[next]
            val dx = end.x - start.x
            val dy = end.y - start.y
            val dz = end.z - start.z
            while (next + 1 < positions.size && (!fadeOut || next + 1 < fadeStart)) {
                val following = positions[next + 1]
                if (dx != following.x - end.x || dy != following.y - end.y || dz != following.z - end.z) break
                end = following
                next++
            }
            val segmentColor = if (fadeOut && i > fadeStart) {
                IRenderer.argb(color, (230f / 255f) * (1f - (i - fadeStart).toFloat() / (fadeEnd - fadeStart)))
            } else baseColor
            val a = Vec3(start.x + offset, start.y + yOffset, start.z + offset)
            val b = Vec3(end.x + offset, end.y + yOffset, end.z + offset)
            IRenderer.line(a, b, segmentColor, width, ignoreDepth)
            if (standUp) {
                val topA = a.add(0.0, 0.03, 0.0)
                val topB = b.add(0.0, 0.03, 0.0)
                IRenderer.line(b, topB, segmentColor, width, ignoreDepth)
                IRenderer.line(topB, topA, segmentColor, width, ignoreDepth)
                IRenderer.line(topA, a, segmentColor, width, ignoreDepth)
            }
            i = next
        }
    }

    internal fun drawBlockOutline(world: Level, pos: BlockPos, state: BlockState, style: GizmoStyle, ignoreDepth: Boolean) {
        val shape = state.getShape(world, pos)
        val bounds = if (shape.isEmpty) AABB(pos) else shape.bounds().move(pos)
        IRenderer.box(bounds.inflate(0.002), style, ignoreDepth)
    }

    @JvmStatic
    @Suppress("UNUSED_PARAMETER")
    fun drawGoal(stack: PoseStack, ctx: IPlayerContext, goal: Goal, partialTicks: Float, color: Color) {
        val animated = settings.renderGoalAnimated.value
        val wave = if (animated) {
            val phase = (((System.nanoTime() / 100000L) % 20000L).toFloat() / 20000f * Math.PI * 2).toFloat()
            Mth.cos(phase.toDouble()).toDouble()
        } else 0.999f.toDouble()
        drawGoal(ctx, goal, partialTicks, color, wave, animated)
    }

    private fun drawGoal(ctx: IPlayerContext, goal: Goal, partialTicks: Float, color: Color, wave: Double, animated: Boolean) {
        when (goal) {
            is IGoalRenderPos -> {
                val pos = goal.getGoalPos()
                val height = if (goal is GoalGetToBlock || goal is GoalTwoBlocks) 1.0 else 2.0
                val minX = pos.x + 0.002
                val maxX = pos.x + 0.998
                val minZ = pos.z + 0.002
                val maxZ = pos.z + 0.998
                val minY = pos.y.toDouble()
                val maxY = pos.y + height
                val width = settings.goalRenderLineWidthPixels.value
                val ignoreDepth = settings.renderGoalIgnoreDepth.value
                IRenderer.box(AABB(minX, minY, minZ, maxX, maxY, maxZ), IRenderer.blockStyle(color, width, 220, 45), ignoreDepth)
                if (animated) {
                    val halfHeight = (maxY - minY) / 2
                    val center = minY + halfHeight
                    val ringColor = IRenderer.argb(color, 180)
                    drawHorizontalQuad(minX, maxX, minZ, maxZ, center + wave * halfHeight, ringColor, width, ignoreDepth)
                    drawHorizontalQuad(minX, maxX, minZ, maxZ, center - wave * halfHeight, ringColor, width, ignoreDepth)
                }
            }
            is GoalXZ -> {
                val world = ctx.world()
                val x = goal.getX()
                val z = goal.getZ()
                if (settings.renderGoalXZBeacon.value) {
                    val time = if (animated) world.gameTime.toFloat() + partialTicks else 0f
                    IRenderer.beacon(x, world.minY, z, world.height, time, color, settings.renderGoalIgnoreDepth.value)
                } else {
                    drawGoalBox(x + 0.002, x + 0.998, z + 0.002, z + 0.998, world.minY.toDouble(), (world.minY.toDouble() + world.height), null, color)
                }
            }
            is GoalComposite -> for (part in goal.goals()!!) drawGoal(ctx, part, partialTicks, color, wave, animated)
            is GoalInverted -> drawGoal(ctx, goal.origin, partialTicks, IRenderer.themedColor(settings.colorInvertedGoalBox, M3Theme.current.error), wave, animated)
            is GoalYLevel -> {
                val pos = ctx.player().position()
                val radius = settings.yLevelBoxSize.value
                drawGoalBox(pos.x - radius, pos.x + radius, pos.z - radius, pos.z + radius,
                    goal.level.toDouble(), goal.level + 2.0, wave, color)
            }
        }
    }

    private fun drawGoalBox(minX: Double, maxX: Double, minZ: Double, maxZ: Double, minY: Double, maxY: Double, wave: Double?, tint: Color) {
        val width = settings.goalRenderLineWidthPixels.value
        val ignoreDepth = settings.renderGoalIgnoreDepth.value
        val color = IRenderer.argb(tint, 220)
        if (wave != null) {
            val halfHeight = (maxY - minY) / 2
            val center = minY + halfHeight
            drawHorizontalQuad(minX, maxX, minZ, maxZ, center + wave * halfHeight, color, width, ignoreDepth)
            drawHorizontalQuad(minX, maxX, minZ, maxZ, center - wave * halfHeight, color, width, ignoreDepth)
        }
        var y = minY
        while (y < maxY) {
            val end = minOf(maxY, y + 16)
            IRenderer.line(Vec3(minX, y, minZ), Vec3(minX, end, minZ), color, width, ignoreDepth)
            IRenderer.line(Vec3(maxX, y, minZ), Vec3(maxX, end, minZ), color, width, ignoreDepth)
            IRenderer.line(Vec3(maxX, y, maxZ), Vec3(maxX, end, maxZ), color, width, ignoreDepth)
            IRenderer.line(Vec3(minX, y, maxZ), Vec3(minX, end, maxZ), color, width, ignoreDepth)
            y = end
        }
    }

    private fun drawHorizontalQuad(minX: Double, maxX: Double, minZ: Double, maxZ: Double, y: Double, color: Int, width: Float, ignoreDepth: Boolean) {
        val a = Vec3(minX, y, minZ)
        val b = Vec3(maxX, y, minZ)
        val c = Vec3(maxX, y, maxZ)
        val d = Vec3(minX, y, maxZ)
        IRenderer.line(a, b, color, width, ignoreDepth)
        IRenderer.line(b, c, color, width, ignoreDepth)
        IRenderer.line(c, d, color, width, ignoreDepth)
        IRenderer.line(d, a, color, width, ignoreDepth)
    }
}
