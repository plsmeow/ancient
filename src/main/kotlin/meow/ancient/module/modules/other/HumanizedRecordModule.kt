package meow.ancient.module.modules.other

import meow.ancient.client.config.ClientStorage
import meow.ancient.client.extensions.OTHER
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.other.ChatUtil
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PacketSentEvent
import meow.ancient.event.events.PlayerMovementSentEvent
import meow.ancient.module.Module
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import sweetie.evaware.flora.api.Commando
import java.io.BufferedWriter
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.util.UUID

object HumanizedRecordModule : Module(name = "HumanizedRecord", category = OTHER) {
    private const val HEADER = "time_ns,type,mouse_dx,mouse_dy,turn_dx,turn_dy,yaw_before,pitch_before,yaw_after,pitch_after"

    private class Session(val path: Path, val partial: Path, val writer: BufferedWriter) {
        val startedAt = System.nanoTime()
        var rows = 0L
        var sentYaw: Float? = null
        var sentPitch = 0f
        var previousYaw: Float? = null
        var previousPitch = 0f
    }

    private var session: Session? = null

    override fun onEnable() {
        if (!inGame) {
            setEnabled(false)
            return
        }
        try {
            val dir = Files.createDirectories(ClientStorage.mouseRecordingsDir)
            val path = dir.resolve("mouse-${UUID.randomUUID()}.csv")
            val partial = path.resolveSibling("${path.fileName}.part")
            val writer = Files.newBufferedWriter(partial, CREATE_NEW, WRITE)
            session = Session(path, partial, writer)
            writer.write(HEADER)
            writer.newLine()
            ChatUtil.send("Запись мыши: $path")
        } catch (e: IOException) {
            fail(e)
        }
    }

    override fun onDisable() {
        val current = session ?: return
        session = null
        try {
            current.writer.close()
            Files.move(current.partial, current.path)
            ChatUtil.success("Запись сохранена (${current.rows} строк): ${current.path}")
        } catch (e: IOException) {
            ChatUtil.error("Не удалось сохранить запись мыши ${current.path}: ${e.message}")
        }
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) = setEnabled(false)

    @Commando
    fun onPacketSent(event: PacketSentEvent) {
        val packet = event.packet as? ServerboundMovePlayerPacket ?: return
        if (!mc.isSameThread || !packet.hasRotation()) return
        val current = session ?: return
        current.sentYaw = packet.getYRot(0f)
        current.sentPitch = packet.getXRot(0f)
    }

    @Commando
    fun onMovementSent(event: PlayerMovementSentEvent) {
        val current = session ?: return
        val yaw = current.sentYaw ?: return
        val pitch = current.sentPitch
        val previous = current.previousYaw
        if (previous != null) {
            writeRow("sent,,,,,$previous,${current.previousPitch},$yaw,$pitch")
        }
        current.previousYaw = yaw
        current.previousPitch = pitch
    }

    fun recordMove(dx: Double, dy: Double) = writeRow("mouse,$dx,$dy,,,,,,")

    fun recordTurn(dx: Double, dy: Double, yawBefore: Float, pitchBefore: Float, yawAfter: Float, pitchAfter: Float) =
        writeRow("turn,,,$dx,$dy,$yawBefore,$pitchBefore,$yawAfter,$pitchAfter")

    private fun writeRow(fields: String) {
        val current = session ?: return
        val elapsed = System.nanoTime() - current.startedAt
        try {
            current.writer.write("$elapsed,$fields")
            current.writer.newLine()
            current.rows++
        } catch (e: IOException) {
            fail(e)
        }
    }

    private fun fail(error: IOException) {
        val current = session
        session = null
        runCatching { current?.writer?.close() }
        setEnabled(false)
        ChatUtil.error("Запись мыши остановлена: ${error.message}")
    }
}
