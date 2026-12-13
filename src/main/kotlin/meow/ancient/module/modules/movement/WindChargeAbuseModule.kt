package meow.ancient.module.modules.movement

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.extensions.currentScreen
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.KeyPressEvent
import meow.ancient.event.events.PacketReceiveEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.network.SilentPacketQueue
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.Holder
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.protocol.common.ClientboundPingPacket
import net.minecraft.network.protocol.common.ServerboundPongPacket
import net.minecraft.network.protocol.game.ClientboundExplodePacket
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.concurrent.CopyOnWriteArrayList

object WindChargeAbuseModule : Module(
    name = "WindCharge Abuse",
    category = MOVEMENT
) {
    private val modeSetting = mode("Mode", "Grim", listOf("Grim", "Vanilla"))
    private val grim get() = modeSetting.isMode("Grim")
    private val releaseAllKey by keybind("Спустить все", InputConstants.UNKNOWN.value)
    private val releaseSingleKey by keybind("Поочередно (1 шт)", InputConstants.UNKNOWN.value)
    private val clearKey by keybind("Очистить заряды", InputConstants.UNKNOWN.value)
    private val chatFeedback by boolean("Вывод в чат", true)

    private class Charge(val vector: Vec3) {
        val pongs = CopyOnWriteArrayList<Int>()
    }

    private val charges = CopyOnWriteArrayList<Charge>()
    private var lastCaptureTime = 0L

    private const val AUTO_RELEASE_MS = 25_000L
    private const val BURST_RANGE = 4.0f
    private const val BURST_VOLUME = 1.0f
    private const val BURST_PITCH = 1.2f
    private val windSoundMarkers = listOf("wind_charge", "breeze", "gust")

    init {
        modeSetting.addListener {
            if (!grim && charges.isNotEmpty()) {
                val player = mc.player ?: return@addListener
                for (charge in charges) {
                    sendPongs(player, charge.pongs)
                    charge.pongs.clear()
                }
            }
        }
    }

    internal fun handles(packet: ClientboundExplodePacket): Boolean =
        isEnabled() && packet.playerKnockback().isPresent && isWindCharge(packet)

    override fun onEnable() {
        charges.clear()
        lastCaptureTime = System.currentTimeMillis()
    }

    override fun onDisable() = clearCharges()

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) = charges.clear()

    @Commando
    fun onPacketReceive(event: PacketReceiveEvent) {
        when (val packet = event.packet) {
            is ClientboundRespawnPacket,
            is ClientboundLoginPacket -> charges.clear()

            is ClientboundExplodePacket -> {
                val knockback = packet.playerKnockback().orElse(null) ?: return
                if (!isWindCharge(packet)) return
                val delayPacket = grim
                val impulse = if (delayPacket) {
                    event.cancel = true
                    knockback
                } else {
                    val saved = Vec3(knockback.x, knockback.y, knockback.z)
                    knockback.x = 0.0
                    knockback.y = 0.0
                    knockback.z = 0.0
                    saved
                }
                charges.add(Charge(impulse))
                lastCaptureTime = System.currentTimeMillis()
                val stored = charges.size
                mc.execute {
                    if (delayPacket) replayBurst(packet)
                    if (chatFeedback) ChatUtil.send("Задержан порыв ветра! Накоплено: $stored")
                }
            }

            is ClientboundPingPacket -> {
                if (!grim) return
                val charge = charges.lastOrNull() ?: return
                event.cancel = true
                charge.pongs.add(packet.id)
            }
        }
    }

    @Commando
    fun onKeyPress(event: KeyPressEvent) {
        if (event.cancel || event.action != InputConstants.PRESS || currentScreen != null) return
        when {
            matches(event.key, releaseAllKey) -> releaseAll()
            matches(event.key, releaseSingleKey) -> releaseSingle()
            matches(event.key, clearKey) -> clearCharges()
        }
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (charges.isEmpty()) return
        if (System.currentTimeMillis() - lastCaptureTime > AUTO_RELEASE_MS) releaseAll()
    }

    private fun matches(key: Int, bind: Int): Boolean =
        bind != InputConstants.UNKNOWN.value && key == bind

    private fun releaseAll() {
        val player = mc.player ?: return
        if (charges.isEmpty()) return
        val count = charges.size
        var total = Vec3.ZERO
        val pongs = ArrayList<Int>()
        for (charge in charges) {
            total = total.add(charge.vector)
            pongs.addAll(charge.pongs)
        }
        charges.clear()
        applyImpulse(player, total)
        sendPongs(player, pongs)
        if (chatFeedback) ChatUtil.send("Выпущено зарядов: $count")
    }

    private fun releaseSingle() {
        val player = mc.player ?: return
        if (charges.isEmpty()) return
        val charge = charges.removeAt(0)
        applyImpulse(player, charge.vector)
        sendPongs(player, charge.pongs)
        if (chatFeedback) ChatUtil.send("Выпущен 1 заряд! (осталось: ${charges.size})")
    }

    private fun clearCharges() {
        val count = charges.size
        charges.clear()
        if (count > 0 && chatFeedback) ChatUtil.send("Очищено зарядов: $count")
    }

    private fun sendPongs(player: LocalPlayer, pongs: List<Int>) {
        val connection = player.connection.connection
        for (id in pongs) SilentPacketQueue.send(connection, ServerboundPongPacket(id))
    }

    private fun applyImpulse(player: LocalPlayer, vector: Vec3) {
        player.push(vector)
        player.resetFallDistance()
        mc.level?.playLocalSound(
            player.x, player.y, player.z,
            SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.PLAYERS,
            BURST_VOLUME, BURST_PITCH, false
        )
    }

    private fun replayBurst(packet: ClientboundExplodePacket) {
        val level = mc.level ?: return
        val center = packet.center()
        val sound = packet.explosionSound()?.value()
        if (packet.playSound() && sound != null) {
            level.playLocalSound(
                center.x, center.y, center.z, sound, SoundSource.BLOCKS, BURST_RANGE,
                (1.0f + (level.random.nextFloat() - level.random.nextFloat()) * 0.2f) * 0.7f, false
            )
        }
        packet.explosionParticle()?.let {
            level.addParticle(it, center.x, center.y, center.z, 1.0, 0.0, 0.0)
        }
    }

    private fun isWindCharge(packet: ClientboundExplodePacket): Boolean =
        isWindSound(packet.explosionSound()) || isWindParticle(packet.explosionParticle())

    private fun isWindSound(sound: Holder<SoundEvent>?): Boolean {
        if (sound == null) return false
        val event = sound.value()
        if (event === SoundEvents.WIND_CHARGE_BURST.value()) return true
        if (event === SoundEvents.BREEZE_WIND_CHARGE_BURST.value()) return true
        val path = sound.unwrapKey().orElse(null)?.identifier()?.path?.lowercase() ?: return false
        return windSoundMarkers.any { path.contains(it) }
    }

    private fun isWindParticle(particle: ParticleOptions?): Boolean =
        particle === ParticleTypes.GUST ||
            particle === ParticleTypes.SMALL_GUST ||
            particle === ParticleTypes.GUST_EMITTER_LARGE ||
            particle === ParticleTypes.GUST_EMITTER_SMALL
}
