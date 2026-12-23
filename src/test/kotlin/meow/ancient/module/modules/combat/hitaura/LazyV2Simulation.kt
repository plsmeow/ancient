package meow.ancient.module.modules.combat.hitaura

import meow.ancient.client.config.ClientStorage
import meow.ancient.client.util.rotation.GCDUtil
import meow.ancient.client.util.movement.DirectionalInput
import meow.ancient.client.util.rotation.MoveFixProcessor
import meow.ancient.client.util.rotation.RayTraceUtil
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.module.modules.combat.hitaura.rotation.impl.HumanizedProfile
import meow.ancient.module.modules.combat.hitaura.rotation.impl.HumanizedRotation
import net.minecraft.util.Mth
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.random.Random

private enum class Duel { STRAFE, ORBIT, JUMP_KNOCKBACK, MIXED }

private class Movement(private val random: Random) {
    private var changeAt = 0
    private var lateral = 0.0
    private var spacing = 0.0

    fun direction(tick: Int, forward: Vec3, side: Vec3, distance: Double): Vec3 {
        if (tick == changeAt) {
            changeAt += random.nextInt(6, 26)
            lateral = random.nextDouble(-0.21, 0.21)
            spacing = random.nextDouble(1.4, 3.6)
        }
        val approach = ((distance - spacing) * 0.28).coerceIn(-0.15, 0.19)
        return forward.scale(approach).add(side.scale(lateral))
    }
}

private class Runner(var position: Vec3) {
    private var velocity = Vec3.ZERO

    fun move(direction: Vec3, jump: Boolean, knockback: Vec3) {
        val horizontal = direction.scale(0.45).add(velocity.x * 0.55, 0.0, velocity.z * 0.55).add(knockback)
        val vertical = when {
            position.y > 0.0 -> (velocity.y - 0.08) * 0.98
            jump -> 0.42
            else -> 0.0
        }
        velocity = horizontal.add(0.0, vertical, 0.0)
        val next = position.add(velocity)
        position = Vec3(next.x, maxOf(0.0, next.y), next.z)
    }
}

private class Metrics {
    var reachable = 0
    var sent = 0
    var holds = 0
    var windows = 0
    var aligned = 0
    var longestMiss = 0
    var losses = 0
    val steps = ArrayList<Float>()

    fun report(duel: Duel) {
        steps.sort()
        println(String.format(Locale.ROOT,
            "%s reachable=%d sentRay=%.1f%% aligned=%d/%d holds=%d misses10t=%d longestMiss=%dt stepP95=%.2f° max=%.2f°",
            duel, reachable, 100.0 * sent / reachable, aligned, windows,
            holds, losses, longestMiss, steps[steps.size * 95 / 100], steps.last()))
    }
}

private class Tracker(private val profile: HumanizedProfile, seed: Int, private val v2: Boolean = true) {
    private val lazy = AuraAimGeometry.LazyAim(Random(seed + 1000))
    private val rotation = HumanizedRotation(wholeGesture = v2)
    var holds = 0

    fun reset() {
        lazy.reset()
        rotation.clearGesture()
    }

    fun update(tick: Int, position: Vec3, box: AABB, prior: Rotation, gcd: Float, approach: Vec3? = null): Rotation {
        val eyes = if (v2 && approach == null) lazy.predictEyes(position, box, tick) else position
        val forecast = approach?.let { AuraAimGeometry.Approach(box, eyes, it, 3.0) }
        val range = if (approach == null) 4.0 else 4.4
        val lazyRange = if (v2) AuraAimGeometry.lazyRange(box, eyes, 3.0, range) else range
        val onTarget = RayTraceUtil.hitBox(box, prior, eyes, lazyRange) != null &&
            forecast?.canHold(prior) != false
        val point = lazy.select(eyes, box, prior, onTarget, maxOf(1f, gcd), keepMovingPoint = v2) {
            forecast?.preferred(it) ?: it
        }
        if (point == null) {
            holds++
            rotation.clearGesture()
            return prior
        }
        val ideal = RotationUtil.getRotationToVec(point, eyes).normalizeTo(prior)
        val angle = prior.angleTo(ideal)
        val desired = if (v2) rotation.step(profile, prior, ideal, angle, tick) else {
            val aim = rotation.swayedAim(prior, ideal, angle, tick, 6f, 1f, 1.15f, 0.22f)
            rotation.step(profile, prior, aim, angle, tick, 0.85f)
        }
        val adjusted = if (v2) AuraAimGeometry.trackLazy(box, eyes, prior, desired, onTarget, lazy, lazyRange) else desired
        return GCDUtil.applyGCD(forecast?.adjust(prior, adjusted, point, v2) ?: adjusted, prior, gcd)
    }
}

private fun simulate(profile: HumanizedProfile, duel: Duel, seed: Int, stats: Metrics) {
    val random = Random(seed)
    val tracker = Tracker(profile, seed)
    val playerMovement = Movement(Random(seed + 2000))
    val targetMovement = Movement(Random(seed + 3000))
    val player = Runner(Vec3.ZERO)
    val target = Runner(Vec3(0.0, 0.0, 3.7))
    var look = Rotation(if (seed % 2 == 0) 65f else -65f, 0f)
    var miss = 0
    var strafe = 1.0
    var reverseAt = 0
    repeat(600) { tick ->
        if (tick == reverseAt) {
            strafe = -strafe
            reverseAt += random.nextInt(8, 24)
        }
        val delta = target.position.subtract(player.position)
        val flat = Vec3(delta.x, 0.0, delta.z)
        val forward = flat.normalize()
        val side = Vec3(forward.z, 0.0, -forward.x)
        val rush = ((flat.length() - 2.45) * 0.25).coerceIn(-0.16, 0.2)
        val mixed = duel == Duel.MIXED
        val jumping = duel == Duel.JUMP_KNOCKBACK || mixed
        val lateral = if (duel == Duel.ORBIT) 0.19 else strafe * 0.16
        val push = if (jumping && tick % 43 == 17) forward.scale(0.48) else Vec3.ZERO
        val playerInput = if (mixed) playerMovement.direction(tick, forward, side, flat.length())
            else forward.scale(rush).add(side.scale(lateral))
        val targetInput = if (mixed) targetMovement.direction(tick, forward.scale(-1.0), side, flat.length())
            else forward.scale(-rush * 0.6).add(side.scale(-lateral))
        player.move(playerInput, jumping && tick % 27 == 0, Vec3.ZERO)
        target.move(targetInput, jumping && tick % 31 == 9, push)

        val eyes = player.position.add(0.0, 1.62, 0.0)
        val box = AABB.ofSize(target.position.add(0.0, 0.9, 0.0), 0.6, 1.8, 0.6)
        val distance = sqrt(box.distanceToSqr(eyes))
        if (distance > 4.0) {
            tracker.reset()
            miss = 0
            return@repeat
        }
        val prior = look
        look = tracker.update(tick, eyes, box, prior, 0.15f)
        check(look.yaw.isFinite() && abs(look.pitch) <= 90f)
        stats.steps.add(prior.angleTo(look))
        if (distance > 3.0) {
            miss = 0
            return@repeat
        }
        stats.reachable++
        val hit = RayTraceUtil.hitBox(box, prior, eyes, 3.0) != null
        if (hit) stats.sent++
        miss = if (hit) 0 else miss + 1
        stats.longestMiss = maxOf(stats.longestMiss, miss)
        if (miss == 10) stats.losses++
        if (tick % 13 == 0) {
            stats.windows++
            if (hit) stats.aligned++
        }
    }
    stats.holds += tracker.holds
}

private fun approachStationary(profile: HumanizedProfile, v2: Boolean, start: Double) {
    val box = AABB.ofSize(Vec3(0.0, 0.9, 0.0), 0.6, 1.8, 0.6)
    var missed = 0
    var first = 0
    var runs = 0
    var worst = 0
    val bends = Curvature()
    for (yaw in listOf(0f, 35f, -65f, 90f, -135f, 179f)) {
        for (seed in 0 until 60) {
            val tracker = Tracker(profile, seed, v2)
            var eyes = Vec3((seed % 3 - 1) * 0.25, 1.62, -start)
            var velocity = Vec3(0.0, 0.0, 0.28)
            var look = Rotation(yaw, (seed % 5 - 2) * 12f)
            var delay = 0
            var ready = false
            for (tick in 0 until 24) {
                val bearing = RotationUtil.getRotationToVec(box.center, eyes).yaw
                val prior = look
                look = tracker.update(tick, eyes, box, prior, 0.15f, velocity.scale(0.55))
                bends.add(prior.deltaTo(look), tick > 0)
                val keys = MoveFixProcessor.transformDirection(DirectionalInput.FORWARDS, bearing, look.yaw)
                val forward = MoveFixProcessor.calculateImpulse(keys.forwards, keys.backwards)
                val side = MoveFixProcessor.calculateImpulse(keys.left, keys.right)
                val heading = MoveFixProcessor.getDirectionYaw(look.yaw, forward, side)
                velocity = velocity.scale(0.55).add(Rotation(heading, 0f).toDirectionVec().scale(0.28 * 0.45))
                val next = eyes.add(velocity)
                if (box.contains(next) || next.distanceToSqr(box.center) > eyes.distanceToSqr(box.center)) break
                eyes = next
                if (box.distanceToSqr(eyes) > 9.0) continue
                if (RayTraceUtil.hitBox(box, look, eyes, 3.0) != null) {
                    ready = true
                    break
                }
                delay++
            }
            runs++
            if (!ready) missed++ else if (delay == 0) first++
            worst = maxOf(worst, delay)
        }
    }
    if (v2 && start > 4.0) bends.report("W+Target")
    println("W+Target v2=$v2 start=$start runs=$runs first=$first missed=$missed worstWait=${worst}t")
}

private class Curvature {
    private val steps = ArrayList<Rotation>(20)
    private val small = ArrayList<Float>()
    private val large = ArrayList<Float>()

    fun add(delta: Rotation, continuous: Boolean) {
        val prior = steps.lastOrNull()
        if (!continuous || steps.size == 20 || prior != null && prior.yaw * delta.yaw + prior.pitch * delta.pitch <= 0f) finish()
        steps.add(delta)
    }

    private fun finish() {
        if (steps.size >= 4) {
            var yaw = 0f
            var pitch = 0f
            for (step in steps) {
                yaw += step.yaw
                pitch += step.pitch
            }
            val length = hypot(yaw, pitch)
            if (length in 15f..120f && abs(yaw) >= abs(pitch)) {
                var cross = 0f
                var peak = 0f
                for (step in steps) {
                    cross += yaw * step.pitch - pitch * step.yaw
                    peak = maxOf(peak, abs(cross))
                }
                val bucket = if (length < 40f) small else large
                bucket.add(100f * peak / (length * length))
            }
        }
        steps.clear()
    }

    fun report(label: String) {
        finish()
        for ((band, values) in listOf("15-40" to small, "40-120" to large)) {
            if (values.isEmpty()) continue
            values.sort()
            println(String.format(Locale.ROOT, "%s bend %s n=%d P25/P50/P75=%.2f/%.2f/%.2f%% straight(<2%%)=%.1f%%",
                label, band, values.size, values[values.size / 4], values[values.size / 2], values[3 * values.size / 4],
                100.0 * values.count { it < 2f } / values.size))
        }
    }
}

private fun capture(profile: HumanizedProfile) {
    val eyes = Vec3(0.0, 1.62, 0.0)
    val box = AABB.ofSize(Vec3(0.0, 0.9, 2.9), 0.6, 1.8, 0.6)
    val bends = Curvature()
    val times = ArrayList<Int>()
    var repeats = 0
    var steps = 0
    for (angle in 30..120 step 5) for (seed in 0 until 30) {
        val tracker = Tracker(profile, seed)
        var look = Rotation(if (seed % 2 == 0) angle.toFloat() else -angle.toFloat(), (seed % 5 - 2) * 6f)
        var lastYaw = 0f
        for (tick in 0 until 30) {
            val prior = look
            look = tracker.update(tick, eyes, box, prior, 0.15f)
            val delta = prior.deltaTo(look)
            bends.add(delta, tick > 0)
            if (tick > 0) {
                if (abs(delta.yaw - lastYaw) < 0.1f) repeats++
                steps++
            }
            lastYaw = delta.yaw
            if (RayTraceUtil.hitBox(box, look, eyes, 3.0) != null) {
                times.add(tick + 1)
                break
            }
        }
    }
    times.sort()
    bends.report("Capture")
    println(String.format(Locale.ROOT, "Capture n=%d ticksP50/P95=%d/%d repeatedYaw=%.1f%%",
        times.size, times[times.size / 2], times[times.size * 95 / 100], 100.0 * repeats / steps))
}

private class Motion {
    private val curvature = Curvature()
    private val speeds = ArrayList<Float>()
    private val vertical = ArrayList<Float>()
    private val changes = ArrayList<Float>()
    private var previous: Rotation? = null

    fun add(delta: Rotation, continuous: Boolean) {
        curvature.add(delta, continuous)
        speeds.add(hypot(delta.yaw, delta.pitch))
        vertical.add(abs(delta.pitch))
        if (continuous) previous?.let { changes.add(hypot(delta.yaw - it.yaw, delta.pitch - it.pitch)) }
        previous = delta
    }

    fun report(label: String) {
        if (speeds.isEmpty()) return
        curvature.report(label)
        speeds.sort()
        vertical.sort()
        changes.sort()
        println(String.format(Locale.ROOT,
            "%s n=%d stepP50/P95=%.2f/%.2f° changeP50/P95=%.2f/%.2f° idle=%.1f%% pitchP50/P95=%.2f/%.2f°",
            label, speeds.size, speeds[speeds.size / 2], speeds[speeds.size * 95 / 100],
            changes.getOrNull(changes.size / 2) ?: Float.NaN, changes.getOrNull(changes.size * 95 / 100) ?: Float.NaN,
            100.0 * speeds.count { it < 0.01f } / speeds.size, vertical[vertical.size / 2], vertical[vertical.size * 95 / 100]))
    }
}

private fun replay(profile: HumanizedProfile, file: Path, sessions: IntRange) {
    var session = 1
    var previousTime = -1
    val tracker = Tracker(profile, 42)
    val manual = Motion()
    val simulated = Motion()
    val manualTracking = Motion()
    val simulatedTracking = Motion()
    var wasOnTarget = false
    val errors = ArrayList<Float>()
    var look = Rotation(0f, 0f)
    var lastTick = -1
    var target = ""
    var consecutive = 0
    Files.newBufferedReader(file).useLines { lines ->
        for (line in lines.drop(1)) {
            val row = line.split(',')
            if (row.size != 21) continue
            val tick = row[0].toInt()
            if (tick < previousTime) session++
            previousTime = tick
            if (session !in sessions || row[2] != "1" || row[7] != "1" || row[15] != "1" || row[14].toDouble() > 4.0) continue
            val actual = Rotation(row[3].toFloat(), row[4].toFloat())
            val restart = tick != lastTick + 1 || row[8] != target
            lastTick = tick
            target = row[8]
            if (restart) {
                tracker.reset()
                look = actual
                consecutive = 0
                continue
            }
            val center = Vec3(row[9].toDouble(), row[10].toDouble(), row[11].toDouble())
            val width = row[12].toDouble()
            val box = AABB.ofSize(center, width, row[13].toDouble(), width)
            val prior = look
            look = tracker.update(tick, Vec3.ZERO, box, prior, row[1].toFloat())
            val recordedStep = Rotation(row[5].toFloat(), row[6].toFloat())
            val simulatedStep = Rotation(Mth.wrapDegrees(look.yaw - prior.yaw), look.pitch - prior.pitch)
            manual.add(recordedStep, consecutive > 0)
            simulated.add(simulatedStep, consecutive > 0)
            if (row[16] == "1") {
                manualTracking.add(recordedStep, consecutive > 0 && wasOnTarget)
                simulatedTracking.add(simulatedStep, consecutive > 0 && wasOnTarget)
            }
            wasOnTarget = row[16] == "1"
            errors.add(actual.angleTo(look))
            consecutive++
        }
    }
    if (errors.isEmpty()) return
    manual.report("Recorded")
    simulated.report("Lazy V2")
    manualTracking.report("Recorded on target")
    simulatedTracking.report("Lazy V2 on same ticks")
    errors.sort()
    println(String.format(Locale.ROOT, "View difference P50/P95=%.2f/%.2f°", errors[errors.size / 2], errors[errors.size * 95 / 100]))
}

fun main(args: Array<String>) {
    val dir = args.firstOrNull()?.takeIf { it.isNotBlank() }?.let { Path.of(it) } ?: ClientStorage.mouseRecordingsDir
    val recording = Regex("mouse-.*\\.csv")
    val files = Files.list(dir).use { paths ->
        paths.filter { Files.isRegularFile(it) && it.fileName.toString().matches(recording) }.toList().toSet()
    }
    val profile = HumanizedProfile.load(dir, files)
    capture(profile)
    for (duel in Duel.entries) {
        val stats = Metrics()
        repeat(20) { simulate(profile, duel, it, stats) }
        stats.report(duel)
    }
    val combat = Path.of("run/ancient/neuro/data/session.csv")
    for (v2 in listOf(true, false)) {
        for (start in listOf(4.65, 3.3, 2.1)) approachStationary(profile, v2, start)
    }
    if (Files.isRegularFile(combat)) {
        val sessions = System.getenv("REPLAY_SESSIONS")?.split('-')
        replay(profile, combat, (sessions?.first()?.toInt() ?: 1)..(sessions?.last()?.toInt() ?: Int.MAX_VALUE))
    }
}
