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

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.navigation.AncientBaritone
import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.command.IBaritoneChatControl.Companion.FORCE_COMMAND_PREFIX
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.Helper
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Vector4f
import java.awt.Color

open class GuiClick : Screen(Component.literal("CLICK")), Helper {
    private val inverseProjectionView = Matrix4f()
    private var renderPlayer: LocalPlayer? = null
    private var renderWorld: Level? = null
    private var clickStart: BlockPos? = null
    private var currentMouseOver: BlockPos? = null

    override fun isPauseScreen(): Boolean = false

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTicks: Float) {}

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTicks: Float) {}

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        val client = Minecraft.getInstance()
        val player = renderPlayer
        val pos = currentMouseOver
        if (player != null && player === client.player && renderWorld === client.level && pos != null) {
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                val start = clickStart
                if (start != null && start != pos) {
                    val manager = BaritoneAPI.getProvider().getPrimaryBaritone().getSelectionManager()
                    manager.removeAllSelections()
                    manager.addSelection(BetterBlockPos(start), BetterBlockPos(pos))
                    val component = Component.literal("Selection made! For usage: " + Baritone.settings().prefix.value + "help sel")
                    component.setStyle(component.style.withColor(ChatFormatting.WHITE)
                        .withClickEvent(ClickEvent.RunCommand(FORCE_COMMAND_PREFIX + "help sel")))
                    Helper.HELPER.logDirect(component)
                } else {
                    AncientBaritone.goto(GoalBlock(pos))
                }
            } else if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
                AncientBaritone.goto(GoalBlock(pos.above()))
            }
        }
        clickStart = null
        return super.mouseReleased(event)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        clickStart = if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) currentMouseOver else null
        return super.mouseClicked(event, doubleClick)
    }

    internal fun onRender(camera: CameraRenderState, player: LocalPlayer) {
        val world = player.level()
        if (renderPlayer !== player || renderWorld !== world) clickStart = null
        renderPlayer = player
        renderWorld = world
        inverseProjectionView.set(camera.projectionMatrix).mul(camera.viewRotationMatrix).invert()
        val client = Minecraft.getInstance()
        val window = client.window
        val x = client.mouseHandler.xpos() / window.screenWidth * 2 - 1
        val y = 1 - client.mouseHandler.ypos() / window.screenHeight * 2
        val near = toWorld(x, y, 1f)
        val middle = toWorld(x, y, 0.5f)
        val origin = camera.pos
        val result = world.clip(ClipContext(near.add(origin),
            near.add(middle.subtract(near).normalize().scale(camera.depthFar.toDouble())).add(origin),
            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player))
        val pos = if (result.type == HitResult.Type.BLOCK) result.blockPos else null
        currentMouseOver = pos
        if (pos == null) return
        val settings = Baritone.settings()
        val theme = M3Theme.current
        PathRenderer.drawBlockOutline(world, pos, world.getBlockState(pos),
            IRenderer.blockStyle(theme.primary.toAwtColor(), settings.goalRenderLineWidthPixels.value), settings.renderSelectionBoxesIgnoreDepth.value)
        val start = clickStart
        if (start != null && start != pos) {
            IRenderer.box(AABB(
                minOf(pos.x, start.x).toDouble(), minOf(pos.y, start.y).toDouble(), minOf(pos.z, start.z).toDouble(),
                maxOf(pos.x, start.x) + 1.0, maxOf(pos.y, start.y) + 1.0, maxOf(pos.z, start.z) + 1.0
            ), IRenderer.blockStyle(theme.tertiary.toAwtColor(), settings.goalRenderLineWidthPixels.value), true)
        }
    }

    private fun toWorld(x: Double, y: Double, z: Float): Vec3 {
        val pos = inverseProjectionView.transform(Vector4f(x.toFloat(), y.toFloat(), z, 1f))
        val inverseW = 1f / pos.w()
        return Vec3((pos.x() * inverseW).toDouble(), (pos.y() * inverseW).toDouble(), (pos.z() * inverseW).toDouble())
    }
}
