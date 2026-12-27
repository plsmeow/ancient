package meow.ancient.module.modules.other

import io.netty.channel.EventLoop
import meow.ancient.client.extensions.OTHER
import meow.ancient.client.extensions.mc
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PacketSendEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.network.SilentPacketQueue
import net.minecraft.network.Connection
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket
import sweetie.evaware.flora.api.Commando
import java.lang.ref.WeakReference
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

object PingSpoofModule : Module("PingSpoof", OTHER) {
    private const val PREDICT = "Predict (Kick Risk)"
    private const val INTERVAL_MS = 15_000L
    private val mode = mode("Mode", "Delay", listOf("Delay", PREDICT))
    private val target = number("Ping", 200.0, 0.0, 5000.0, 1.0, 0, "ms")
    private val pending = mutableSetOf<PacketSendEvent>()
    private var connection: Connection? = null
    private var lastLatency = 0
    private var delay = 0
    private var prediction: ScheduledFuture<*>? = null
    private var previousId = 0L
    private var previousTime = 0L
    private var stableIntervals = 0
    private var lead = 0
    private var sentConnection: WeakReference<Connection>? = null
    private var sentId = 0L

    init {
        mode.addListener { resetTiming() }
        target.addListener { resetTiming() }
    }

    @Synchronized
    private fun resetTiming() {
        prediction?.cancel(false)
        prediction = null
        previousTime = 0L
        stableIntervals = 0
        lead = 0
        connection = null
    }

    @Commando
    @Synchronized
    fun onUpdate(event: PlayerUpdateEvent) {
        val player = mc.player ?: return
        val current = player.connection.connection
        if (current.isMemoryConnection) return
        val latency = player.connection.getPlayerInfo(player.uuid)?.latency?.coerceAtLeast(0) ?: return
        val requested = target.getInt()
        if (current !== connection) {
            resetTiming()
            connection = current
            delay = (requested - latency).coerceAtLeast(0)
        } else if (lead == 0 && latency != lastLatency) {
            delay = (delay + (requested - latency) / 4).coerceIn(0, requested)
        }
        lastLatency = latency
    }

    @Synchronized
    fun onKeepAlive(event: PacketSendEvent, packet: ServerboundKeepAlivePacket, loop: EventLoop) {
        val current = event.connection
        if (sentConnection?.get() === current) {
            event.cancel = packet.id == sentId
            sentConnection = null
        }
        if (current !== connection) return
        prediction?.cancel(false)
        prediction = null
        if (!event.cancel) lead = 0
        if (mode.isMode(PREDICT) && delay == 0 && (lead > 0 || lastLatency > target.getInt())) {
            predict(current, packet.id, loop)
        } else {
            stableIntervals = 0
            previousTime = 0L
        }
        if (event.cancel || delay == 0) return
        pending.add(event)
        event.cancel = true
        loop.schedule({ release(event) }, delay.toLong(), TimeUnit.MILLISECONDS)
    }

    private fun predict(current: Connection, id: Long, loop: EventLoop) {
        val now = System.nanoTime()
        val elapsed = TimeUnit.NANOSECONDS.toMillis(now - previousTime)
        stableIntervals = if (previousTime != 0L && id - previousId == INTERVAL_MS &&
            elapsed in (INTERVAL_MS - 5)..(INTERVAL_MS + 5)
        ) stableIntervals + 1 else 0
        previousId = id
        previousTime = now
        if (stableIntervals < 4) {
            lead = 0
            return
        }

        val advance = if (lead > 0) lead else minOf(lastLatency - target.getInt(), lastLatency - 10, 250)
        if (advance <= 0) return
        prediction = loop.schedule({
            synchronized(this) {
                if (connection === current && previousTime == now && current.isConnected &&
                    delay == 0 && (lead > 0 || lastLatency >= advance + 10)
                ) {
                    lead = advance
                    sentConnection = WeakReference(current)
                    sentId = id + INTERVAL_MS
                    SilentPacketQueue.send(current, ServerboundKeepAlivePacket(sentId))
                }
            }
        }, INTERVAL_MS - advance, TimeUnit.MILLISECONDS)
    }

    @Synchronized
    private fun release(event: PacketSendEvent) {
        if (pending.remove(event) && event.connection.isConnected) {
            SilentPacketQueue.send(event.connection, event.packet)
        }
    }

    @Commando
    @Synchronized
    fun onDisconnect(event: ClientDisconnectEvent) {
        resetTiming()
        sentConnection = null
        pending.clear()
    }

    @Synchronized
    override fun onDisable() {
        resetTiming()
        pending.toList().forEach(::release)
    }
}
