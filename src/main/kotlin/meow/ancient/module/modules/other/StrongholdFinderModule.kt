package meow.ancient.module.modules.other

import kotlinx.coroutines.*
import meow.ancient.client.extensions.OTHER
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.hud.HudNotificationCenter
import meow.ancient.client.util.gps.Waypoint
import meow.ancient.client.util.gps.Waypoints
import meow.ancient.event.events.*
import meow.ancient.module.Module
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.world.entity.projectile.EyeOfEnder
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.dimension.DimensionType
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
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

    private data class Throw(val origin: Vec3, val tick: Int, val expires: Int)
    private class Flight(val eye: EyeOfEnder, val origin: Vec3, val tick: Int) {
        var sampled = false
    }

    private val pending = ArrayDeque<Throw>()
    private val flights = mutableListOf<Flight>()
    private val samples = mutableListOf<EyeBearing>()
    private val portals = StrongholdPortals()
    private var portal: StrongholdPortal? = null
    private var world: ClientLevel? = null
    private val worker = CoroutineScope(Dispatchers.Default.limitedParallelism(1))
    private var job: Job? = null
    private var estimator: StrongholdEstimator? = null
    private var candidates = emptyList<StrongholdCandidate>()
    private var lastAnnounced: StrongholdCandidate? = null

    init {
        ClientChunkEvents.CHUNK_LOAD.register { level, chunk -> if (level === world) portals.scan(chunk) }
        ClientChunkEvents.CHUNK_UNLOAD.register { level, chunk -> if (level === world) portals.forget(chunk) }
        ClientEntityEvents.ENTITY_LOAD.register { entity, level ->
            if (level === world && entity is EyeOfEnder) track(entity)
        }
        LevelRenderEvents.BEFORE_GIZMOS.register {
            if (world == null || world !== mc.level || mc.gui.hud.isHidden) return@register
            for (flight in flights) StrongholdRenderer.eye(flight.eye)
            val target = visiblePortal()
            if (target != null) StrongholdRenderer.portal(target)
            else StrongholdRenderer.prediction(samples, candidates, rays, bestChunk, topChunks)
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
        portal = null
    }

    private fun clearPrediction() {
        job?.cancel()
        job = null
        samples.clear()
        candidates = emptyList()
        lastAnnounced = null
    }

    private fun updateWorld() {
        val level = mc.level?.takeIf {
            it.dimension() != Level.NETHER && it.dimension() != Level.END && it.dimensionType().skybox() != DimensionType.Skybox.END
        }
        if (level === world) return
        clearWorld()
        if (reset) clearPrediction()
        val player = mc.player ?: return
        world = level ?: return
        portals.refresh(level, player.chunkPosition(), mc.options.renderDistance().get() + 3, initial = true)
        for (entity in level.entitiesForRendering()) {
            if (entity is EyeOfEnder) track(entity)
        }
    }

    private fun updatePortal(origin: Vec3) {
        val previous = portal
        portal = portals.nearest(origin)
        val found = portal ?: return
        if (!found.complete || previous?.complete == true && previous.center == found.center) return
        if (setWaypoint) markStronghold()
        if (announce) {
            val pos = found.position
            HudNotificationCenter.push(name, "Портал Края: ${pos.x} ${pos.y} ${pos.z}", true)
        }
    }

    @Commando
    fun onReceive(event: PacketReceiveEvent) {
        if (event.cancel) return
        val level = world ?: return
        when (val packet = event.packet) {
            is ClientboundBlockUpdatePacket -> mc.execute {
                if (level === world) portals.update(packet.pos, packet.blockState)
            }
            is ClientboundSectionBlocksUpdatePacket -> mc.execute {
                if (level === world) packet.runUpdates(portals::update)
            }
        }
    }

    @Commando
    fun onSent(event: PacketSentEvent) {
        val hand = when (val packet = event.packet) {
            is ServerboundUseItemPacket -> packet.hand
            is ServerboundUseItemOnPacket -> packet.hand()
            else -> return
        }
        val player = mc.player ?: return
        if (world == null || world !== mc.level || player.getItemInHand(hand).item != Items.ENDER_EYE) return
        val tick = player.tickCount
        if (pending.lastOrNull()?.tick == tick) return
        val ping = player.connection.getPlayerInfo(player.uuid)?.latency ?: 0
        pending.addLast(Throw(player.position(), tick, tick + maxAge.toInt() + (ping / 50 + 1).coerceIn(1, 80)))
    }

    private fun track(eye: EyeOfEnder) {
        val player = mc.player ?: return
        val tick = player.tickCount
        var match: Throw? = null
        var best = spawnDistance * spawnDistance
        for (attempt in pending) {
            if (tick !in attempt.tick..attempt.expires) continue
            val dx = attempt.origin.x - eye.x
            val dz = attempt.origin.z - eye.z
            val distance = dx * dx + dz * dz
            if (distance <= best) {
                best = distance
                match = attempt
            }
        }
        if (match != null) {
            pending.remove(match)
        } else {
            val distance = player.distanceToSqr(eye)
            if (distance > (spawnDistance + 12) * (spawnDistance + 12)) return
            if (!player.isHolding(Items.ENDER_EYE) && distance > 4.0) return
            if (world?.players()?.any { it !== player && it.distanceToSqr(eye) < distance } == true) return
        }
        flights.add(Flight(eye, eye.position(), tick))
    }

    @Commando
    fun onTick(event: PlayerUpdateEvent) {
        updateWorld()
        val level = world ?: return
        val player = mc.player ?: return
        val tick = player.tickCount
        portals.refresh(level, player.chunkPosition(), mc.options.renderDistance().get() + 3, initial = false)
        updatePortal(player.position())
        while (pending.isNotEmpty() && tick !in pending.first().tick..pending.first().expires) pending.removeFirst()
        if (flights.isEmpty()) return
        val previous = samples.size
        for (flight in flights) {
            if (flight.sampled) continue
            val eye = flight.eye
            val age = tick - flight.tick
            val finalSample = age >= maxAge || eye.isRemoved
            if (age < delay && !finalSample) continue
            val origin = flight.origin
            val synced = eye.positionCodec.base
            val position = if (finalSample && synced.x == origin.x && synced.z == origin.z) eye.position() else synced
            val dx = position.x - origin.x
            val dz = position.z - origin.z
            val travel = dx * dx + dz * dz
            if (travel < 16.0 && !finalSample) continue
            flight.sampled = true
            if (travel == 0.0 || eye.deltaMovement.horizontalDistance() < minSpeed && travel < minSpeed * minSpeed * age * age) continue
            samples.add(EyeBearing(origin, atan2(dz, dx)))
            HudNotificationCenter.push(name, "Замер №${samples.size}", true)
        }
        flights.removeAll { it.eye.isRemoved }
        if (previous != samples.size) predict(true)
    }

    private fun markStronghold() {
        val level = world ?: return
        if (level !== mc.level) return
        val target = portal?.takeIf { it.complete }?.center ?: run {
            val best = candidates.firstOrNull() ?: return
            Vec3(best.blockX.toDouble(), samples.last().origin.y, best.blockZ.toDouble())
        }
        Waypoints.put(Waypoint("Stronghold", target.x, target.y, target.z, level.dimension().identifier().toString()))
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
                job = null
                if (portal?.complete == true) return@execute
                val best = result.firstOrNull() ?: return@execute
                if (setWaypoint) markStronghold()
                if (notify && announce && (lastAnnounced?.x != best.x || lastAnnounced?.z != best.z)) {
                    HudNotificationCenter.push(name, "Прогноз крепости: ${best.blockX}, ${best.blockZ}", true)
                    lastAnnounced = best
                }
            }
        }
    }

    private fun visiblePortal() = portal?.takeIf { it.complete || it.blocks.size >= 3 || candidates.isEmpty() }

    @Commando
    fun onOverlay(event: OverlayRenderEvent) {
        if (world == null || world !== mc.level || mc.gui.hud.isHidden) return
        for (flight in flights) StrongholdRenderer.eyeTag(flight.eye, event.partialTicks)
        StrongholdRenderer.overlay(event.partialTicks, visiblePortal(), candidates.firstOrNull(), samples.size, job != null)
    }
}
