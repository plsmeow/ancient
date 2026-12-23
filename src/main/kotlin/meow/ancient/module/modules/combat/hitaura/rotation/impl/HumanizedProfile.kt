package meow.ancient.module.modules.combat.hitaura.rotation.impl

import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.abs
import kotlin.math.hypot

internal class HumanizedProfile private constructor(
    private val tickStrokes: List<Stroke>,
    private val gestures: List<Stroke>
) {
    data class Offset(val yaw: Float, val pitch: Float)
    data class Frame(val timeNs: Long, val yaw: Double, val pitch: Double)

    private class Stroke(
        val frames: List<Frame>,
        val start: Int,
        val end: Int,
        val yaw: Float,
        val pitch: Float,
        val length: Float,
        val pathRatio: Float,
        val tickEntry: Offset,
        val tickAligned: Boolean,
        val bend: Float = 0f
    )

    class Plan(
        private val frames: List<Frame>,
        private val start: Int,
        private val end: Int,
        private val real: Float,
        private val imaginary: Float
    ) {
        private val origin = frames.getOrNull(start - 1)
        private val startedAt = origin?.timeNs ?: frames[start].timeNs
        private val durationNs = frames[end - 1].timeNs - startedAt
        val tickCount = ((durationNs + TICK_NS - 1) / TICK_NS).toInt().coerceAtLeast(1)

        fun tickOffset(tick: Int): Offset = sampleAt(minOf(durationNs, tick * TICK_NS))

        private fun sampleAt(elapsedNs: Long): Offset {
            if (elapsedNs < 0L) return Offset(0f, 0f)
            var lo = start
            var hi = end
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (frames[mid].timeNs - startedAt <= elapsedNs) lo = mid + 1 else hi = mid
            }
            val frame = frames[lo - 1]
            val yaw = frame.yaw - (origin?.yaw ?: 0.0)
            val pitch = frame.pitch - (origin?.pitch ?: 0.0)
            return Offset((yaw * real - pitch * imaginary).toFloat(), (yaw * imaginary + pitch * real).toFloat())
        }
    }

    fun tickPlan(yaw: Float, pitch: Float, previous: Offset? = null, wholeGesture: Boolean = false): Plan {
        val strokes = if (wholeGesture) gestures else tickStrokes
        val length = hypot(yaw, pitch)
        var lower = 0
        var upper = strokes.size
        while (lower < upper) {
            val mid = (lower + upper) ushr 1
            if (strokes[mid].length < length) lower = mid + 1 else upper = mid
        }
        var best = strokes.first()
        var bestError = Float.POSITIVE_INFINITY
        var bestReal = 1f
        var bestImaginary = 0f
        for (direction in 0..1) {
            var index = if (direction == 0) lower else lower - 1
            val step = if (direction == 0) 1 else -1
            while (index in strokes.indices) {
                val stroke = strokes[index]
                index += step
                val sum = length + stroke.length
                val gap = (length - stroke.length) / sum
                if (gap * gap > bestError) break
                val dy = yaw - stroke.yaw
                val dp = pitch - stroke.pitch
                val directionError = (dy * dy + dp * dp) / (sum * sum)
                var error = directionError * stroke.pathRatio
                if (wholeGesture) {
                    val ticks = stroke.end - stroke.start
                    val excess = (stroke.pathRatio - 1.15f).coerceAtLeast(0f)
                    error = 0.25f * directionError + 4f * gap * gap + excess * excess
                    if (length >= 15f) {
                        val bendError = stroke.bend - if (length < 40f) 0.12f else 0.1f
                        error += bendError * bendError
                    }
                    if (length >= 10f && ticks < 3) error += 0.1f * (3 - ticks)
                    if (length >= 15f && ticks > 9) error += 0.005f * (ticks - 9)
                }
                if (error > bestError) continue
                val norm = stroke.yaw * stroke.yaw + stroke.pitch * stroke.pitch
                val real = (yaw * stroke.yaw + pitch * stroke.pitch) / norm
                val imaginary = (pitch * stroke.yaw - yaw * stroke.pitch) / norm
                if (previous != null) {
                    val entry = stroke.tickEntry
                    val entryYaw = entry.yaw * real - entry.pitch * imaginary
                    val entryPitch = entry.yaw * imaginary + entry.pitch * real
                    val vy = entryYaw - previous.yaw
                    val vp = entryPitch - previous.pitch
                    val motion = entryYaw * entryYaw + entryPitch * entryPitch +
                        previous.yaw * previous.yaw + previous.pitch * previous.pitch
                    val joinWeight = if (wholeGesture) 0.025f else JOIN_WEIGHT
                    error += joinWeight * (vy * vy + vp * vp) / (motion + 0.0001f)
                }
                val preferAligned = previous == null && stroke.tickAligned != best.tickAligned
                if (error < bestError || error == bestError &&
                    (if (preferAligned) stroke.tickAligned else !wholeGesture && stroke.pathRatio < best.pathRatio)
                ) {
                    bestError = error
                    best = stroke
                    bestReal = real
                    bestImaginary = imaginary
                }
            }
        }
        return Plan(best.frames, best.start, best.end, bestReal, bestImaginary)
    }

    companion object {
        private const val SEARCH_INTERVAL_NS = 5_000_000L
        private const val JOIN_WEIGHT = 0.0025f
        private const val TICK_NS = 50_000_000L
        private const val WINDOW_STRIDE = TICK_NS / SEARCH_INTERVAL_NS
        private const val MAX_DURATION_NS = 400_000_000L
        private const val MAX_FRAME_GAP_NS = 100_000_000L
        private const val MAX_RECORDINGS = 4
        private const val HEADER = "time_ns,type,mouse_dx,mouse_dy,turn_dx,turn_dy,yaw_before,pitch_before,yaw_after,pitch_after"

        fun load(directory: Path, files: Set<Path>): HumanizedProfile {
            val recent = files.filter { Files.size(it) > HEADER.length + 2L }
                .sortedWith(compareByDescending<Path> { Files.getLastModifiedTime(it) }.thenBy { it.fileName })
                .take(MAX_RECORDINGS)
            val strokes = ArrayList<Stroke>()
            val sent = ArrayList<Stroke>()
            val tickTurns = ArrayList<Stroke>()
            val gestures = ArrayList<Stroke>()
            for (file in recent) readFile(file, strokes, sent, tickTurns, gestures)
            val base = if (strokes.isNotEmpty()) strokes else sent
            require(base.isNotEmpty()) { "В $directory нет пригодных поворотов. Сделай запись через HumanizedRecord." }
            base.sortBy { it.length }
            val ticks = when {
                sent.isNotEmpty() -> sent
                tickTurns.isNotEmpty() -> tickTurns
                else -> base.filter { it.tickAligned }
            }.sortedBy { it.length }
            gestures.sortBy { it.length }
            val windows = ticks.ifEmpty { base }
            return HumanizedProfile(windows, gestures.ifEmpty { windows })
        }

        private class TurnEvent(val timeNs: Long, val yaw: Double, val pitch: Double)

        private fun readFile(
            file: Path,
            strokes: MutableList<Stroke>,
            sent: MutableList<Stroke>,
            tickTurns: MutableList<Stroke>,
            gestures: MutableList<Stroke>
        ) {
            Files.newBufferedReader(file).use { reader ->
                if (reader.readLine() != HEADER) return
                var frames = ArrayList<Frame>()
                var packets = ArrayList<Frame>()
                var events = ArrayList<TurnEvent>()
                var lastPacket = -1L
                var lastTime = -1L
                var yaw = 0.0
                var pitch = 0.0
                reader.lineSequence().forEach { line ->
                    val separator = line.indexOf(',')
                    if (separator <= 0) return@forEach
                    val packet = line.startsWith(",sent,", separator)
                    if (!packet && !line.startsWith(",turn,", separator)) return@forEach
                    val time = line.substring(0, separator).toLongOrNull() ?: return@forEach
                    if (time < 0L) return@forEach
                    val fields = line.split(',')
                    if (fields.size != 10) return@forEach
                    val yawBefore = fields[6].toFloatOrNull() ?: return@forEach
                    val pitchBefore = fields[7].toFloatOrNull() ?: return@forEach
                    val yawAfter = fields[8].toFloatOrNull() ?: return@forEach
                    val pitchAfter = fields[9].toFloatOrNull() ?: return@forEach
                    val dy = Math.IEEEremainder(yawAfter.toDouble() - yawBefore, 360.0)
                    val dp = pitchAfter.toDouble() - pitchBefore
                    if (!dy.isFinite() || pitchBefore !in -90f..90f || pitchAfter !in -90f..90f) return@forEach
                    if (packet) {
                        if (packets.isEmpty()) {
                            packets.add(Frame(0L, 0.0, 0.0))
                        }
                        if (lastPacket >= 0L && (time < lastPacket || time - lastPacket > MAX_FRAME_GAP_NS)) {
                            collectStrokes(packets, sent)
                            packets = ArrayList()
                            packets.add(Frame(0L, 0.0, 0.0))
                        }
                        lastPacket = time
                        val prior = packets.last()
                        packets.add(Frame(packets.size * TICK_NS, prior.yaw + dy, prior.pitch + dp))
                        return@forEach
                    }
                    if (lastTime >= 0L && (time < lastTime || time - lastTime > MAX_FRAME_GAP_NS)) {
                        collectStrokes(frames, strokes)
                        collectTickStrokes(events, tickTurns, gestures)
                        frames = ArrayList()
                        events = ArrayList()
                        yaw = 0.0
                        pitch = 0.0
                    }
                    lastTime = time
                    if (dy == 0.0 && dp == 0.0) return@forEach
                    events.add(TurnEvent(time, dy, dp))
                    yaw += dy
                    pitch += dp
                    frames.add(Frame(time, yaw, pitch))
                }
                collectStrokes(frames, strokes)
                collectTickStrokes(events, tickTurns, gestures)
                collectStrokes(packets, sent)
            }
        }

        private fun collectTickStrokes(events: List<TurnEvent>, strokes: MutableList<Stroke>, gestures: MutableList<Stroke>) {
            if (events.isEmpty()) return
            val firstTick = events.first().timeNs / TICK_NS
            val lastTick = events.last().timeNs / TICK_NS
            val tickTotal = (lastTick - firstTick + 1).toInt()
            if (tickTotal <= 0) return
            val frames = ArrayList<Frame>(tickTotal + 1)
            frames.add(Frame(0L, 0.0, 0.0))
            var eventIndex = 0
            var yaw = 0.0
            var pitch = 0.0
            val yawStep = DoubleArray(tickTotal)
            val pitchStep = DoubleArray(tickTotal)
            for (tick in 0 until tickTotal) {
                val limit = (firstTick + tick + 1) * TICK_NS
                var dy = 0.0
                var dp = 0.0
                while (eventIndex < events.size && events[eventIndex].timeNs < limit) {
                    dy += events[eventIndex].yaw
                    dp += events[eventIndex].pitch
                    eventIndex++
                }
                yawStep[tick] = dy
                pitchStep[tick] = dp
                yaw += dy
                pitch += dp
                frames.add(Frame((tick + 1) * TICK_NS, yaw, pitch))
            }
            var start = 0
            while (start < tickTotal) {
                var end = start + 1
                var path = hypot(yawStep[start], pitchStep[start])
                while (end < tickTotal && end - start < 20 &&
                    yawStep[end] * yawStep[end - 1] + pitchStep[end] * pitchStep[end - 1] > 0.0
                ) {
                    path += hypot(yawStep[end], pitchStep[end])
                    end++
                }
                val dy = (frames[end].yaw - frames[start].yaw).toFloat()
                val dp = (frames[end].pitch - frames[start].pitch).toFloat()
                val length = hypot(dy, dp)
                if (length >= 0.05f && path <= length * 1.5) {
                    val entry = Offset(yawStep[start].toFloat(), pitchStep[start].toFloat())
                    var peak = 0.0
                    for (i in start + 1 until end) {
                        val x = frames[i].yaw - frames[start].yaw
                        val y = frames[i].pitch - frames[start].pitch
                        peak = maxOf(peak, abs(dy * y - dp * x))
                    }
                    val bend = (peak / (length * length)).toFloat()
                    gestures.add(Stroke(frames, start + 1, end + 1, dy, dp, length, (path / length).toFloat(), entry, true, bend))
                }
                start = end
            }
            val maxTicks = (MAX_DURATION_NS / TICK_NS).toInt().coerceAtLeast(1)
            for (startTick in 0 until tickTotal) {
                var path = 0.0
                val maxEnd = minOf(tickTotal, startTick + maxTicks)
                for (endTick in startTick until maxEnd) {
                    path += hypot(yawStep[endTick], pitchStep[endTick])
                    val start = startTick + 1
                    val end = endTick + 2
                    val origin = frames[startTick]
                    val last = frames[end - 1]
                    val netYaw = (last.yaw - origin.yaw).toFloat()
                    val netPitch = (last.pitch - origin.pitch).toFloat()
                    val length = hypot(netYaw, netPitch)
                    if (length < 0.05f) continue
                    val ratio = maxOf(1f, (path / length).toFloat())
                    val entry = Offset(yawStep[startTick].toFloat(), pitchStep[startTick].toFloat())
                    strokes.add(Stroke(frames, start, end, netYaw, netPitch, length, ratio, entry, true))
                }
            }
        }

        private fun collectStrokes(frames: List<Frame>, strokes: MutableList<Stroke>) {
            if (frames.isEmpty()) return
            val boundaries = ArrayList<Int>()
            boundaries.add(0)
            for (i in 1 until frames.size) {
                if (frames[i].timeNs / SEARCH_INTERVAL_NS != frames[i - 1].timeNs / SEARCH_INTERVAL_NS) boundaries.add(i)
            }
            boundaries.add(frames.size)
            for (i in 0 until boundaries.lastIndex) {
                val start = boundaries[i]
                val origin = frames.getOrNull(start - 1)
                val yaw = origin?.yaw ?: 0.0
                val pitch = origin?.pitch ?: 0.0
                val first = frames[start]
                val startBucket = first.timeNs / SEARCH_INTERVAL_NS
                val startsTick = origin == null || origin.timeNs / TICK_NS != first.timeNs / TICK_NS
                var entryEnd = start
                while (entryEnd + 1 < frames.size && frames[entryEnd + 1].timeNs - first.timeNs < SEARCH_INTERVAL_NS) entryEnd++
                val entry = Offset((frames[entryEnd].yaw - yaw).toFloat(), (frames[entryEnd].pitch - pitch).toFloat())
                var distance = 0.0
                var tickDistance = 0.0
                var tickEntry: Offset? = null
                var tickYaw = yaw
                var tickPitch = pitch
                var previousYaw = yaw
                var previousPitch = pitch
                for (j in i + 1..boundaries.lastIndex) {
                    val end = boundaries[j]
                    val last = frames[end - 1]
                    if (last.timeNs - first.timeNs > MAX_DURATION_NS) break
                    distance += hypot(last.yaw - previousYaw, last.pitch - previousPitch)
                    previousYaw = last.yaw
                    previousPitch = last.pitch
                    val tickAligned = startsTick && (end == frames.size || frames[end].timeNs / TICK_NS != last.timeNs / TICK_NS)
                    if (tickAligned) {
                        if (tickEntry == null) tickEntry = Offset((last.yaw - yaw).toFloat(), (last.pitch - pitch).toFloat())
                        tickDistance += hypot(last.yaw - tickYaw, last.pitch - tickPitch)
                        tickYaw = last.yaw
                        tickPitch = last.pitch
                    } else if (end < frames.size) {
                        val bucket = last.timeNs / SEARCH_INTERVAL_NS - startBucket
                        val nextBucket = frames[end].timeNs / SEARCH_INTERVAL_NS - startBucket
                        if (bucket / WINDOW_STRIDE == nextBucket / WINDOW_STRIDE) continue
                    }
                    val dy = (last.yaw - yaw).toFloat()
                    val dp = (last.pitch - pitch).toFloat()
                    val length = hypot(dy, dp)
                    if (length >= 0.05f) {
                        val initial = if (entryEnd < end) entry else Offset(dy, dp)
                        val path = if (tickAligned) tickDistance else distance
                        val ratio = maxOf(1f, (path / length).toFloat())
                        strokes.add(Stroke(frames, start, end, dy, dp, length, ratio, tickEntry ?: initial, tickAligned))
                    }
                }
            }
        }
    }
}
