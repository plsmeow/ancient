package meow.ancient.module.modules.movement

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.engine.controls.ClientRenderPipeline
import meow.ancient.client.util.render.engine.controls.MatrixControl
import meow.ancient.client.util.render.font.Fonts
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.KeyPressEvent
import meow.ancient.event.events.PacketReceiveEvent
import meow.ancient.event.events.PacketSendEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.setting.KeybindSetting
import meow.ancient.network.SilentPacketQueue
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket
import net.minecraft.network.protocol.common.ServerboundPongPacket
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket
import net.minecraft.network.protocol.cookie.ServerboundCookieResponsePacket
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket
import net.minecraft.network.protocol.game.ServerboundAttackPacket
import net.minecraft.network.protocol.game.ServerboundChatAckPacket
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket
import net.minecraft.network.protocol.game.ServerboundChatPacket
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket
import net.minecraft.network.protocol.game.ServerboundConfigurationAcknowledgedPacket
import net.minecraft.network.protocol.game.ServerboundInteractPacket
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket
import net.minecraft.network.protocol.game.ServerboundPunchPacket
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.network.protocol.login.ServerboundCustomQueryAnswerPacket
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object BlinkModule : Module(
    name = "Blink",
    category = MOVEMENT,
    description = "Holds outgoing packets and releases them on demand"
) {
    private enum class PendingAction { ATTACK, BREAK, PLACE, USE }

    private val cancelKey = keybind("Cancel Key", InputConstants.UNKNOWN.value)
    private val tickLimit = boolean("Tick Limit", true)
    private val limitTicks = number("Limit", 100.0, 1.0, 2000.0, 1.0, 0, "t", isVisible = { tickLimit.value })
    private val limitMode = mode("Limit Mode", "Disable", listOf("Disable", "Restart"), isVisible = { tickLimit.value })
    private val releaseOnAction = boolean("Release on Actions", true)
    private val renderOrigin = boolean("Origin Box", true)
    private val renderFill = boolean("Origin Fill", true, isVisible = { renderOrigin.value })
    private val originWalls = boolean("Origin Through Walls", true, isVisible = { renderOrigin.value })
    private val originWidth = number("Origin Width", 2.0, 0.5, 5.0, 0.5, 1, isVisible = { renderOrigin.value })
    private val renderTicks = boolean("Ticks Counter", true)

    private val queued = ArrayDeque<Packet<*>>()
    private var active = false
    private var ticks = 0
    private var origin = Vec3.ZERO
    private var originBox: AABB? = null
    private var pendingAction: PendingAction? = null
    private var externalOwned = false
    private var discarding = false
    private var rendererRegistered = false

    override fun onEnable() {
        queued.clear()
        active = false
        ticks = 0
        pendingAction = null
        discarding = false
        originBox = null
        if (!rendererRegistered) {
            LevelRenderEvents.BEFORE_GIZMOS.register { _ -> renderOriginBox() }
            rendererRegistered = true
        }
        beginBlink()
    }

    override fun onDisable() {
        if (discarding) queued.clear() else release()
        active = false
        ticks = 0
        pendingAction = null
        originBox = null
        discarding = false
        externalOwned = false
    }

    fun beginExternal() {
        val wasEnabled = isEnabled()
        if (!wasEnabled) {
            externalOwned = true
            setEnabled(true, false)
        }
        if (isEnabled() && !active && pendingAction == null) beginBlink()
    }

    fun endExternal() {
        if (active) release()
        pendingAction = null
        if (externalOwned) {
            setEnabled(false, false)
        } else if (isEnabled()) {
            beginBlink()
        }
    }

    fun abortExternal() {
        queued.clear()
        active = false
        ticks = 0
        pendingAction = null
        originBox = null
        if (externalOwned) {
            setEnabled(false, false)
        }
    }

    fun renderTicksOverlay() {
        if (!isEnabled() || !active || !renderTicks.value || !inGame || mc.gui.screen() != null) return
        if (mc.gui.hud.isHidden || RenderUtils.currentGraphics == null) return
        val centerX = mc.window.guiScaledWidth / 2f
        val centerY = mc.window.guiScaledHeight / 2f
        Fonts.google_sans_medium.drawCenteredString(
            MatrixControl.matrix4fStack,
            "${ticks}t",
            centerX,
            centerY + 12f,
            8f,
            M3Theme.current.onSurface,
            shadow = true,
            pipeline = ClientRenderPipeline.HUD_TEXT
        )
    }

    @Commando
    fun onKeyPress(event: KeyPressEvent) {
        if (event.action != InputConstants.PRESS || event.cancel) return
        val key = cancelKey.value
        if (key == InputConstants.UNKNOWN.value || event.key != key) return
        if (mc.gui.screen() != null && KeybindSetting.isMouseButton(key)) return
        cancelToOrigin()
        event.cancel = true
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled() || mc.player == null) return
        if (!active) {
            val pending = pendingAction
            if (pending != null) {
                if (canResume(pending)) {
                    pendingAction = null
                    beginBlink()
                }
            } else {
                beginBlink()
            }
            return
        }
        ticks++
        if (!tickLimit.value || ticks < limitTicks.value.toInt()) return
        release()
        if (limitMode.value == "Restart") beginBlink() else setEnabled(false, !externalOwned)
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        if (!active || event.cancel) return
        val packet = event.packet
        if (!shouldFreeze(packet)) return
        if (releaseOnAction.value) {
            val action = classifyAction(packet)
            if (action != null) {
                release()
                pendingAction = action
                return
            }
        }
        if (queued.size >= MAX_QUEUED_PACKETS) {
            release()
            beginBlink()
            return
        }
        event.cancel = true
        queued.addLast(packet)
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        if (event.cancel || !active) return
        when (event.packet) {
            is ClientboundPlayerPositionPacket, is ClientboundRespawnPacket -> abortExternal()
            else -> Unit
        }
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) {
        abortExternal()
    }

    private fun beginBlink() {
        if (active) return
        val player = mc.player ?: return
        if (!player.connection.connection.isConnected) return
        active = true
        ticks = 0
        pendingAction = null
        origin = player.position()
        originBox = player.boundingBox
    }

    private fun release() {
        active = false
        val connection = mc.player?.connection?.connection
        if (connection != null && connection.isConnected) {
            while (queued.isNotEmpty()) SilentPacketQueue.send(connection, queued.removeFirst())
        } else {
            queued.clear()
        }
        val player = mc.player ?: return
        origin = player.position()
        originBox = player.boundingBox
    }

    private fun cancelToOrigin() {
        if (!isEnabled()) return
        val player = mc.player
        val target = origin
        queued.clear()
        active = false
        ticks = 0
        pendingAction = null
        discarding = true
        if (player != null) {
            player.setPos(target.x, target.y, target.z)
            player.deltaMovement = Vec3.ZERO
            player.resetFallDistance()
        }
        setEnabled(false, !externalOwned)
    }

    private fun canResume(action: PendingAction): Boolean = when (action) {
        PendingAction.USE -> mc.player?.isUsingItem != true
        PendingAction.BREAK -> mc.gameMode?.isDestroying != true
        PendingAction.ATTACK, PendingAction.PLACE -> true
    }

    private fun classifyAction(packet: Packet<*>): PendingAction? = when (packet) {
        is ServerboundAttackPacket,
        is ServerboundInteractPacket,
        is ServerboundPunchPacket -> PendingAction.ATTACK

        is ServerboundUseItemOnPacket -> PendingAction.PLACE
        is ServerboundUseItemPacket -> PendingAction.USE

        is ServerboundPlayerActionPacket -> when (packet.action) {
            ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
            ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
            ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK -> PendingAction.BREAK

            ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM -> PendingAction.USE
            ServerboundPlayerActionPacket.Action.STAB -> PendingAction.ATTACK
            else -> null
        }

        else -> null
    }

    private fun shouldFreeze(packet: Packet<*>): Boolean = when (packet) {
        is ServerboundKeepAlivePacket,
        is ServerboundPongPacket,
        is ServerboundClientInformationPacket,
        is ServerboundCustomPayloadPacket,
        is ServerboundResourcePackPacket,
        is ServerboundCookieResponsePacket,
        is ServerboundCustomQueryAnswerPacket,
        is ServerboundAcceptTeleportationPacket,
        is ServerboundChunkBatchReceivedPacket,
        is ServerboundClientCommandPacket,
        is ServerboundClientTickEndPacket,
        is ServerboundPlayerLoadedPacket,
        is ServerboundConfigurationAcknowledgedPacket,
        is ServerboundChatPacket,
        is ServerboundChatCommandPacket,
        is ServerboundChatCommandSignedPacket,
        is ServerboundChatAckPacket,
        is ServerboundPingRequestPacket -> false

        else -> true
    }

    private fun renderOriginBox() {
        if (!isEnabled() || !renderOrigin.value || originBox == null) return
        if (!active && pendingAction == null) return
        val palette = M3Theme.current
        val fade = if (active) 1f else 0.5f
        val stroke = palette.primary.alpha((190 * fade).toInt())
        val style = if (renderFill.value) {
            GizmoStyle.strokeAndFill(
                stroke.argb,
                originWidth.value.toFloat(),
                palette.primary.alpha((55 * fade).toInt()).argb
            )
        } else {
            GizmoStyle.stroke(stroke.argb, originWidth.value.toFloat())
        }
        val box = originBox ?: return
        if (originWalls.value) Gizmos.cuboid(box, style).setAlwaysOnTop()
        else Gizmos.cuboid(box, style)
    }

    private const val MAX_QUEUED_PACKETS = 4096
}
