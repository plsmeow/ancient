package meow.ancient.module.modules.render

import meow.ancient.client.extensions.RENDER
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.other.color.Color4b
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerTickEndEvent
import meow.ancient.module.Module
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import java.util.IdentityHashMap

object TrailsModule : Module(
    name = "Trails",
    category = RENDER
) {
    private val self by boolean("Self", true)
    private val others by boolean("Other Players", true)
    private val tint by color("Color", 151, 129, 255, 220)
    private val lifetime by number("Lifetime", 1.5, 0.3, 5.0, 0.1, 1, "s")
    private val width by number("Width", 3.0, 0.5, 8.0, 0.5, 1)

    private const val MAX_STEP_SQUARED = 16.0
    private const val HEIGHT = 0.12
    private val trails = IdentityHashMap<AbstractClientPlayer, Trail>()
    private var world: ClientLevel? = null
    private var registered = false
    private var frame = 0

    override fun onEnable() {
        if (registered) return
        LevelRenderEvents.BEFORE_GIZMOS.register { _ ->
            if (isEnabled()) update(render = true)
        }
        registered = true
    }

    override fun onDisable() = reset()

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) = reset()

    @Commando
    fun onTickEnd(event: PlayerTickEndEvent) = update(render = false)

    private fun reset() {
        trails.clear()
        world = null
    }

    private fun update(render: Boolean) {
        val level = mc.level ?: return reset()
        val local = mc.player ?: return reset()
        if (world !== level) {
            trails.clear()
            world = level
        }

        frame++
        val duration = (lifetime * 20).toFloat()
        val delta = if (render) mc.deltaTracker.getGameTimeDeltaPartialTick(false) else 0f
        for (player in level.players()) {
            if (!player.isAlive || player.isRemoved || player.isSpectator) continue
            if (player === local) {
                if (!self) continue
            } else if (!others || player.isInvisibleTo(local)) continue

            val trail = trails.getOrPut(player) { Trail() }
            trail.lastSeen = frame
            trail.sample(player, duration)
            if (render) trail.draw(delta, duration, tint, width.toFloat())
        }
        trails.values.removeIf { it.lastSeen != frame }
    }

    private class Segment(val from: Vec3, val to: Vec3, val tick: Int)

    private class Trail {
        private val segments = ArrayDeque<Segment>()
        private var tick = -1
        var lastSeen = 0

        fun sample(player: AbstractClientPlayer, duration: Float) {
            if (tick == player.tickCount) return
            tick = player.tickCount
            while (segments.isNotEmpty() && tick - segments.first().tick > duration) {
                segments.removeFirst()
            }

            val distance = player.distanceToSqr(player.xo, player.yo, player.zo)
            if (distance > MAX_STEP_SQUARED) {
                segments.clear()
                return
            }
            if (distance < 1e-8) return

            val previous = segments.lastOrNull()?.to
            val from = if (previous != null && previous.distanceToSqr(player.xo, player.yo + HEIGHT, player.zo) < 1e-8) {
                previous
            } else {
                Vec3(player.xo, player.yo + HEIGHT, player.zo)
            }
            segments.addLast(Segment(from, player.position().add(0.0, HEIGHT, 0.0), tick))
        }

        fun draw(delta: Float, duration: Float, color: Color4b, width: Float) {
            for (index in segments.indices) {
                val segment = segments[index]
                val age = tick - segment.tick + delta - 1f
                if (age >= duration) continue
                val remaining = 1f - age.coerceAtLeast(0f) / duration
                val alpha = (color.a * remaining * remaining * (3f - 2f * remaining)).toInt()
                if (alpha == 0) continue
                val end = if (segment.tick == tick) {
                    if (delta <= 0f) continue
                    segment.from.lerp(segment.to, delta.toDouble())
                } else segment.to
                Gizmos.line(segment.from, end, color.alpha(alpha).argb, width)
            }
        }
    }
}
