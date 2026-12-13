package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.MovementInputEvent
import meow.ancient.event.events.PacketSentEvent
import meow.ancient.event.events.PacketReceiveEvent
import meow.ancient.event.events.PacketSendEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.movement.WindChargeAbuseModule
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.tags.DamageTypeTags
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.common.ClientboundPingPacket
import net.minecraft.network.protocol.common.ServerboundPongPacket
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket
import net.minecraft.network.protocol.game.ClientboundExplodePacket
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket
import net.minecraft.network.protocol.game.ServerboundAttackPacket
import net.minecraft.network.protocol.game.ServerboundInteractPacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundSpectatorActionPacket
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.random.Random

object VelocityModule : Module(
    name = "Velocity",
    category = COMBAT
) {
    private val modeSetting = mode("Mode", "Grim", listOf("Cancel", "Grim", "Grim 2.3.71", "JumpReset"))
    val mode by modeSetting
    private val jumpReset get() = mode == "JumpReset"
    private val chance by number("Chance", 100.0, 0.0, 100.0, 1.0, 0, "%", { jumpReset })
    private val byHits by boolean("Jump By Received Hits", false, isVisible = { jumpReset })
    private val minHits by number("Min Hits", 2.0, 0.0, 10.0, 1.0, 0, isVisible = { jumpReset && byHits })
    private val maxHits by number("Max Hits", 2.0, 0.0, 10.0, 1.0, 0, isVisible = { jumpReset && byHits })
    private val byDelay by boolean("Jump By Delay", true, isVisible = { jumpReset })
    private val minTicks by number("Min Ticks", 2.0, 0.0, 20.0, 1.0, 0, isVisible = { jumpReset && byDelay })
    private val maxTicks by number("Max Ticks", 2.0, 0.0, 20.0, 1.0, 0, isVisible = { jumpReset && byDelay })
    private var jumpLimit = 0
    private var hitsUntilJump = 0
    private var ticksUntilJump = 0
    @Volatile private var fallDamageTicks = 0
    val fix by boolean(
        name = "Fix",
        value = false,
        isVisible = { mode == "Grim" }
    )
    val fixDelay by number(
        name = "Fix Delay",
        value = 100.0,
        min = 0.0,
        max = 1000.0,
        step = 10.0,
        precision = 0,
        unit = "ms",
        isVisible = { mode == "Grim" && fix }
    )

    @Volatile
    private var lastVelocityTime = 0L

    @Volatile
    private var velocityCanceled = false

    @Volatile
    private var cancelNextVelocity = false

    @Volatile
    private var delay = false

    @Volatile private var waitForPing = false
    @Volatile private var waitForUpdate = false
    @Volatile private var shouldSkip = false
    @Volatile private var blockConfirmed = false
    @Volatile private var pongSent = false
    private var freezeTicks = 0
    private var freezeThisTick = false
    private var sentPitch = Float.NaN
    private val queueLock = Any()
    private var incomingQueue = ArrayDeque<Packet<*>>()
    private const val MAX_FREEZE_TICKS = 20

    init {
        modeSetting.addListener {
            if (isEnabled()) {
                flushIncomingQueue()
                reset()
            }
        }
    }

    private fun rollJumpLimits() {
        hitsUntilJump = Random.nextInt(minOf(minHits, maxHits).toInt(), maxOf(minHits, maxHits).toInt() + 1)
        ticksUntilJump = Random.nextInt(minOf(minTicks, maxTicks).toInt(), maxOf(minTicks, maxTicks).toInt() + 1)
    }

    @Commando
    fun onInput(event: MovementInputEvent) {
        if (!jumpReset) return
        val player = mc.player ?: return
        if (event.input !== player.input) return
        val hit = player.hurtTime == 9
        val ready = when {
            byHits -> jumpLimit >= hitsUntilJump
            byDelay -> jumpLimit >= ticksUntilJump
            else -> true
        }
        if (hit && player.onGround() && player.isSprinting && fallDamageTicks == 0 && ready &&
            (chance >= 100.0 || Random.nextDouble(100.0) < chance)) {
            event.input.makeJump()
            jumpLimit = 0
            rollJumpLimits()
        } else if (!byHits || hit) {
            jumpLimit++
        }
    }

    override fun onEnable() = reset()

    override fun onDisable() {
        flushIncomingQueue()
        reset()
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) {
        reset()
    }

    fun shouldFreezeTick(): Boolean = freezeThisTick

    private fun isLocalVelocity(packet: Packet<*>, player: net.minecraft.client.player.LocalPlayer): Boolean =
        packet is ClientboundSetEntityMotionPacket && packet.id == player.id ||
            packet is ClientboundExplodePacket && packet.playerKnockback().isPresent

    private fun reset() {
        velocityCanceled = false
        lastVelocityTime = 0L
        cancelNextVelocity = false
        synchronized(queueLock) {
            delay = false
            incomingQueue.clear()
        }
        waitForUpdate = false
        waitForPing = false
        blockConfirmed = false
        pongSent = false
        shouldSkip = false
        freezeThisTick = false
        freezeTicks = 0
        sentPitch = Float.NaN
        fallDamageTicks = 0
        jumpLimit = 0
        if (jumpReset) rollJumpLimits()
    }

    private fun flushIncomingQueue(endDelay: Boolean = true) {
        val listener = mc.connection
        val packets = synchronized(queueLock) {
            if (endDelay) delay = false
            if (incomingQueue.isEmpty()) return
            incomingQueue.also { incomingQueue = ArrayDeque() }
        }
        if (listener == null) return
        mc.execute {
            if (listener !== mc.connection) return@execute
            for (packet in packets) {
                @Suppress("UNCHECKED_CAST")
                (packet as Packet<net.minecraft.network.PacketListener>).handle(listener)
            }
        }
    }

    @Commando
    fun onPacketSent(event: PacketSentEvent) {
        if (mode != "Grim 2.3.71") return
        val packet = event.packet as? ServerboundMovePlayerPacket ?: return
        sentPitch = packet.getXRot(sentPitch)
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        if (mode != "Grim 2.3.71") return
        when (val packet = event.packet) {
            is ServerboundInteractPacket,
            is ServerboundAttackPacket,
            is ServerboundSpectatorActionPacket,
            is ServerboundUseItemOnPacket -> shouldSkip = true

            is ServerboundMovePlayerPacket -> {
                if (packet.hasPosition() && waitForUpdate) event.cancel = true
            }

            is ServerboundPongPacket -> if (waitForPing) pongSent = true
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (jumpReset) {
            if (fallDamageTicks > 0) fallDamageTicks--
            return
        }
        if (mode != "Grim 2.3.71") return
        val player = mc.player ?: return
        val gameMode = mc.gameMode ?: return
        if (blockConfirmed) {
            blockConfirmed = false
            waitForPing = true
        }
        if (pongSent) {
            pongSent = false
            waitForUpdate = false
            waitForPing = false
        }
        if (delay && !shouldSkip && !player.isUsingItem) {
            val eye = player.getEyePosition(1f)
            val direction = Vec3.directionFromRotation(90f, RotationManager.getServerRotation().yaw)
            val reach = maxOf(player.blockInteractionRange(), player.entityInteractionRange())
            val trace = player.level().clip(ClipContext(eye, eye.add(direction.scale(reach)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player))
            if (trace.blockPos.relative(trace.direction) == player.blockPosition()) {
                flushIncomingQueue()
                val hand = InteractionHand.MAIN_HAND
                val result = gameMode.useItemOn(player, hand, trace)
                if (result is InteractionResult.Success && result.swingSource() == InteractionResult.SwingSource.PREDICTED) {
                    player.swing(hand, player.mainHandItem.interactAnimation, false)
                }
                val pitch = if (sentPitch.isNaN()) RotationManager.getServerRotation().pitch else sentPitch
                val movement = if (pitch != 90f) {
                    ServerboundMovePlayerPacket.Rot(player.yRot, 90f, player.onGround(), player.horizontalCollision)
                } else {
                    ServerboundMovePlayerPacket.StatusOnly(player.onGround(), player.horizontalCollision)
                }
                player.connection.send(movement)
                freezeTicks = 0
                waitForUpdate = true
            }
        }
        freezeThisTick = waitForUpdate
        if (waitForUpdate && ++freezeTicks > MAX_FREEZE_TICKS) {
            waitForUpdate = false
            waitForPing = false
            blockConfirmed = false
            pongSent = false
        }
        shouldSkip = false
    }

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        val player = mc.player
        if (player == null || mc.connection == null) {
            reset()
            return
        }

        if (event.cancel) return
        val packet = event.packet
        if (jumpReset) {
            if (packet is ClientboundDamageEventPacket && packet.entityId == player.id) {
                fallDamageTicks = if (packet.sourceType.`is`(DamageTypeTags.IS_FALL)) 10 else 0
            } else if (packet is ClientboundRespawnPacket || packet is ClientboundLoginPacket) {
                reset()
            }
            return
        }

        if (mode == "Grim 2.3.71") {
            if (waitForUpdate) {
                if (packet is ClientboundBlockUpdatePacket && packet.pos == player.blockPosition()) blockConfirmed = true
                return
            }
            if (delay) {
                when (packet) {
                    is ClientboundSystemChatPacket, is ClientboundDisguisedChatPacket -> return
                    is ClientboundSoundPacket -> if (packet.sound.value() == SoundEvents.PLAYER_HURT) return
                    is ClientboundPlayerPositionPacket, is ClientboundDisconnectPacket,
                    is ClientboundRespawnPacket, is ClientboundLoginPacket -> return flushIncomingQueue(endDelay = false)
                    is ClientboundSetHealthPacket -> if (packet.health <= 0f) return flushIncomingQueue(endDelay = false)
                }
                synchronized(queueLock) {
                    if (delay) {
                        incomingQueue.addLast(packet)
                        event.cancel = true
                    }
                }
                return
            }
            if (packet is ClientboundDamageEventPacket && packet.entityId == player.id) {
                cancelNextVelocity = true
            } else if (cancelNextVelocity && isLocalVelocity(packet, player)) {
                event.cancel = true
                delay = true
                cancelNextVelocity = false
            }
            return
        }

        when (packet) {
            is ClientboundSetEntityMotionPacket -> {
                if (packet.id != player.id) return
                event.cancel = true
                if (mode == "Grim") {
                    velocityCanceled = true
                    lastVelocityTime = System.currentTimeMillis()
                }
            }
            is ClientboundPingPacket -> {
                if (mode != "Grim") return
                if (!fix) {
                    event.cancel = true
                    return
                }
                if (!velocityCanceled) return
                if (System.currentTimeMillis() - lastVelocityTime < fixDelay.toLong()) {
                    event.cancel = true
                } else {
                    velocityCanceled = false
                }
            }
            is ClientboundExplodePacket -> {
                if (WindChargeAbuseModule.handles(packet)) return
                val knockback = packet.playerKnockback()
                if (knockback.isPresent) {
                    val vec = knockback.get()
                    vec.x = 0.0
                    vec.y = 0.0
                    vec.z = 0.0
                }
            }
        }
    }
}
