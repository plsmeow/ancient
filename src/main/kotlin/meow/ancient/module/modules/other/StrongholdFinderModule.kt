package meow.ancient.module.modules.other

import kotlinx.coroutines.*
import meow.ancient.client.extensions.OTHER
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.hud.HudNotificationCenter
import meow.ancient.client.util.gps.Waypoint
import meow.ancient.client.util.gps.Waypoints
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.event.events.*
import meow.ancient.module.Module
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.world.entity.projectile.EyeOfEnder
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.chunk.status.ChunkStatus
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.Locale
import kotlin.math.atan2

object StrongholdFinderModule : Module("StrongholdFinder", OTHER) {
    private val sigma by number("Sigma", 0.03, 0.005, 0.2, 0.001, 3, "°").addListener { predict(false) }
    private val count by number("Hypothesis Count", 20000.0, 2000.0, 100000.0, 1.0, 0).addListener {
        estimator = null
        predict(false)
    }
    private val same by boolean("Require Same Stronghold Across Throws", true).addListener { predict(false) }
    private val delay by number("Sample Delay Ticks", 2.0, 0.0, 10.0, 1.0, 0)
    private val minSpeed by number("Min Eye Horizontal Speed", 0.02, 0.001, 0.2, 0.001, 3)
    private val maxAge by number("Max Sample Age Ticks", 20.0, 5.0, 100.0, 1.0, 0)
    private val spawnDistance by number("Max Eye Spawn Distance", 8.0, 1.0, 32.0)
    private val top by number("Show Top Candidates", 3.0, 1.0, 10.0, 1.0, 0).addListener { predict(false) }
    private val rays by boolean("Render Rays", true)
    private val bestChunk by boolean("Render Best Chunk", true)
    private val topChunks by boolean("Render Top Chunks", true)
    private val announce by boolean("Announce Prediction", true)
    private val setWaypoint by boolean("Set Waypoint", false).addListener { if (it) markStronghold() }
    private val reset by boolean("Reset On World Change", true)

    private data class Throw(val origin: Vec3, val tick: Int)
    private data class Flight(val eye: EyeOfEnder, val origin: Vec3, val tick: Int)

    private val pending = ArrayDeque<Throw>()
    private val flights = mutableListOf<Flight>()
    private val samples = mutableListOf<EyeBearing>()
    private val portals = mutableMapOf<BlockPos, Int>()
    private var world: ClientLevel? = null
    private val worker = CoroutineScope(Dispatchers.Default.limitedParallelism(1))
    private var job: Job? = null
    private var estimator: StrongholdEstimator? = null
    private var candidates = emptyList<StrongholdCandidate>()
    private var lastAnnounced: StrongholdCandidate? = null
    private var overlay = emptyList<String>()

    init {
        ClientChunkEvents.CHUNK_LOAD.register { level, chunk -> if (level === world) scan(chunk) }
        ClientChunkEvents.CHUNK_UNLOAD.register { level, chunk -> if (level === world) forget(chunk) }
        ClientEntityEvents.ENTITY_LOAD.register { entity, level ->
            if (level === world && entity is EyeOfEnder && pending.isNotEmpty()) track(entity)
        }
    }

    override fun onEnable() = updateWorld()

    override fun onDisable() {
        clearWorld()
        clearPrediction()
        estimator = null
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) {
        clearWorld()
        if (reset) clearPrediction()
    }

    private fun clearWorld() {
        world = null
        pending.clear()
        flights.clear()
        portals.clear()
    }

    private fun clearPrediction() {
        job?.cancel()
        job = null
        samples.clear()
        candidates = emptyList()
        overlay = emptyList()
        lastAnnounced = null
    }

    private fun updateWorld() {
        val level = mc.level?.takeIf { it.dimension() == Level.OVERWORLD }
        if (level === world) return
        clearWorld()
        if (reset) clearPrediction()
        val player = mc.player ?: return
        world = level ?: return
        val center = player.chunkPosition()
        val radius = mc.options.renderDistance().get() + 3
        for (x in center.x - radius..center.x + radius) {
            for (z in center.z - radius..center.z + radius) {
                val chunk = level.getChunk(x, z, ChunkStatus.FULL, false) as? LevelChunk ?: continue
                scan(chunk)
            }
        }
    }

    private fun forget(chunk: LevelChunk) {
        if (portals.isNotEmpty()) portals.keys.removeIf { chunk.pos.contains(it) }
    }

    private fun scan(chunk: LevelChunk) {
        forget(chunk)
        chunk.findBlocks({ it.block == Blocks.END_PORTAL || it.block == Blocks.END_PORTAL_FRAME }, ::updateBlock)
    }

    private fun updateBlock(pos: BlockPos, state: BlockState) {
        when (state.block) {
            Blocks.END_PORTAL -> portals[pos.immutable()] = 0x00dcff
            Blocks.END_PORTAL_FRAME -> portals[pos.immutable()] = 0xffd700
            else -> portals.remove(pos)
        }
    }

    @Commando
    fun onReceive(event: PacketReceiveEvent) {
        val level = world ?: return
        when (val packet = event.packet) {
            is ClientboundBlockUpdatePacket -> mc.execute {
                if (level === world) updateBlock(packet.pos, packet.blockState)
            }
            is ClientboundSectionBlocksUpdatePacket -> mc.execute {
                if (level === world) packet.runUpdates(::updateBlock)
            }
        }
    }

    @Commando
    fun onSent(event: PacketSentEvent) {
        val packet = event.packet as? ServerboundUseItemPacket ?: return
        val player = mc.player ?: return
        if (world == null || world !== mc.level || player.getItemInHand(packet.hand).item != Items.ENDER_EYE) return
        pending.addLast(Throw(player.position(), player.tickCount))
    }

    private fun track(eye: EyeOfEnder) {
        val tick = mc.player?.tickCount ?: return
        var match: Throw? = null
        var best = spawnDistance * spawnDistance
        for (attempt in pending) {
            if (tick - attempt.tick !in 0..maxAge.toInt()) continue
            val dx = attempt.origin.x - eye.x
            val dz = attempt.origin.z - eye.z
            val distance = dx * dx + dz * dz
            if (distance <= best) {
                best = distance
                match = attempt
            }
        }
        if (match == null) return
        pending.remove(match)
        flights.add(Flight(eye, eye.position(), tick))
    }

    @Commando
    fun onTick(event: PlayerUpdateEvent) {
        updateWorld()
        if (world == null) return
        val tick = mc.player?.tickCount ?: return
        while (pending.isNotEmpty() && tick - pending.first().tick > maxAge) pending.removeFirst()
        if (flights.isEmpty()) return
        val previous = samples.size
        flights.removeAll { (eye, origin, spawn) ->
            if (eye.isRemoved) return@removeAll true
            if (tick - spawn < delay || eye.deltaMovement.horizontalDistance() < minSpeed) return@removeAll false
            val dx = eye.x - origin.x
            val dz = eye.z - origin.z
            if (dx == 0.0 && dz == 0.0) return@removeAll false
            samples.add(EyeBearing(origin, atan2(dz, dx)))
            HudNotificationCenter.push(name, "Замер №${samples.size}", true)
            true
        }
        if (previous != samples.size) predict(true)
    }

    private fun markStronghold() {
        val level = world ?: return
        if (level !== mc.level) return
        val best = candidates.firstOrNull() ?: return
        val y = samples.last().origin.y
        Waypoints.put(Waypoint("Stronghold", best.x * 16.0 + 8, y, best.z * 16.0 + 8, level.dimension().identifier().toString()))
    }

    private fun predict(notify: Boolean) {
        if (samples.isEmpty()) return
        job?.cancel()
        val bearings = samples.toList()
        val size = count.toInt()
        val deviation = sigma
        val requireSame = same
        val limit = top.toInt()
        val cached = estimator
        job = worker.launch {
            val model = cached ?: StrongholdEstimator(size)
            val result = model.estimate(bearings, deviation, requireSame, limit)
            val request = coroutineContext.job
            mc.execute {
                if (job !== request) return@execute
                estimator = model
                candidates = result
                val best = result.firstOrNull()
                if (best == null) {
                    overlay = emptyList()
                    return@execute
                }
                if (setWaypoint) markStronghold()
                val chance = "%.1f%%".format(Locale.ROOT, best.probability * 100)
                val chunk = "Чанк: ${best.x}, ${best.z} ($chance)"
                overlay = listOf(name, "Замеров: ${bearings.size} | Sigma: %.3f°".format(Locale.ROOT, deviation),
                    chunk, "/tp ${best.x * 16 + 8} ~ ${best.z * 16 + 8}")
                if (notify && announce && (lastAnnounced?.x != best.x || lastAnnounced?.z != best.z)) {
                    HudNotificationCenter.push(name, chunk, true)
                    lastAnnounced = best
                }
            }
        }
    }

    @Commando
    fun onOverlay(event: OverlayRenderEvent) {
        if (world == null || portals.isNotEmpty() || overlay.isEmpty() || mc.gui.hud.isHidden) return
        val graphics = RenderUtils.currentGraphics ?: return
        val font = mc.font
        overlay.forEachIndexed { index, text ->
            graphics.text(font, text, (graphics.guiWidth() - font.width(text)) / 2,
                graphics.guiHeight() / 2 + 10 + index * (font.lineHeight + 1), -1)
        }
    }

    @Commando
    fun onRender(event: WorldRenderEvent) {
        if (world == null || world !== mc.level) return
        val player = mc.player ?: return
        val start = player.getPosition(event.tickDelta)
        if (portals.isNotEmpty()) {
            for ((pos, color) in portals) plane(pos.x, pos.y + 0.01, pos.z, 1, color, 170)
            val target = Vec3.atCenterOf(portals.keys.minBy { it.distToCenterSqr(start) })
            val from = start.add(0.0, 0.05, 0.0)
            val direction = Vec3(target.x - from.x, 0.0, target.z - from.z).normalize()
            Gizmos.line(from, target, 0xdcff5050.toInt(), 2f).setAlwaysOnTop()
            Gizmos.line(from, from.add(direction.scale(2.0)), 0xdcff5050.toInt(), 2f).setAlwaysOnTop()
            return
        }
        if (rays) for (sample in samples) Gizmos.line(sample.origin, sample.end, 0xaaffffff.toInt(), 2f).setAlwaysOnTop()
        candidates.forEachIndexed { index, candidate ->
            if (if (index == 0) bestChunk else topChunks) {
                plane(candidate.x * 16, start.y, candidate.z * 16, 16, if (index == 0) 0x00aaff else 0xffaa00,
                    (45 + candidate.probability * 170).toInt().coerceAtMost(200))
            }
        }
    }

    private fun plane(x: Int, y: Double, z: Int, size: Int, color: Int, alpha: Int) {
        val box = AABB(x.toDouble(), y, z.toDouble(), (x + size).toDouble(), y + 0.01, (z + size).toDouble())
        val style = GizmoStyle.strokeAndFill(color or 0xff000000.toInt(), 1f, color or (alpha shl 24))
        Gizmos.cuboid(box, style).setAlwaysOnTop()
    }
}
