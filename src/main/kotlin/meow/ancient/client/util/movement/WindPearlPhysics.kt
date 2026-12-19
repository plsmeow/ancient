package meow.ancient.client.util.movement

import meow.ancient.client.util.rotation.Rotation
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.atan2
import kotlin.math.sqrt

internal object WindPearlPhysics {
    const val MAX_DELAY = 24
    private const val MAX_FLIGHT = 32
    private const val SPEED = 1.5
    private const val WIND_SPREAD = SPEED * 0.0172275
    private const val WIND_HALF_WIDTH = 0.15625
    private const val WIND_BOTTOM = 0.15
    private const val WIND_HEIGHT = 0.3125

    data class Launch(val eye: Vec3, val movement: Vec3)
    data class Pearl(val position: Vec3, val velocity: Vec3, val gravity: Double = 0.03)
    data class Intercept(val delay: Int, val rotation: Rotation)

    fun launchPearl(launch: Launch, look: Rotation): Pearl = Pearl(
        launch.eye.add(0.0, -0.1f.toDouble(), 0.0),
        look.toDirectionVec().scale(SPEED).add(launch.movement)
    )

    fun trace(
        pearl: Pearl,
        inWater: (Vec3) -> Boolean,
        clear: (Vec3, Vec3) -> Boolean
    ): List<Vec3> = buildList {
        var position = pearl.position
        var velocity = pearl.velocity
        add(position)
        repeat(MAX_DELAY + MAX_FLIGHT + 2) {
            val drag = if (inWater(position)) 0.8f else 0.99f
            velocity = velocity.add(0.0, -pearl.gravity, 0.0).scale(drag.toDouble())
            val end = position.add(velocity)
            if (!clear(position, end)) return@buildList
            add(end)
            position = end
        }
    }

    fun intercept(
        path: List<Vec3>, age: Int, launches: List<Launch>, minDelay: Int, yaw: Float,
        clearWind: (Vec3, Vec3) -> Boolean
    ): Intercept? {
        var best: Intercept? = null
        var bestCost = Double.POSITIVE_INFINITY
        for (delay in minDelay until launches.size) {
            val launch = launches[delay]
            val launchAge = age + delay
            val flightLimit = minOf(MAX_FLIGHT, path.lastIndex - launchAge - 1)
            for (flight in 1..flightLimit) {
                val baseCost = flight + delay * 0.75
                if (baseCost - 3 >= bestCost) break
                val tick = launchAge + flight
                val start = path[tick]
                val end = path[tick + 1]
                val segment = end.subtract(start)
                if (segment.lengthSqr() < 1e-8) continue
                val driftedEye = launch.eye.add(launch.movement.scale(flight.toDouble()))
                val centerOffset = WIND_HEIGHT * 0.5 - WIND_BOTTOM
                val relative = start.subtract(driftedEye).add(0.0, -centerOffset, 0.0)
                val distance = SPEED * flight
                val lengthSq = segment.lengthSqr()
                val closest = -relative.dot(segment) / lengthSq
                val nearestSq = relative.add(segment.scale(closest)).lengthSqr()
                val roots = sqrt(((distance * distance - nearestSq) / lengthSq).coerceAtLeast(0.0))
                val margin = ((tick - 1) / 20.0).coerceIn(0.0, 0.3)
                val uncertainty = WIND_SPREAD * flight * 0.7
                for (fraction in doubleArrayOf(closest - roots, closest + roots, 0.0, 0.5, 1.0)) {
                    val direction = relative.add(segment.scale(fraction.coerceIn(0.0, 1.0))).normalize()
                    if (direction == Vec3.ZERO) continue
                    val position = driftedEye.add(direction.scale(distance))
                    val hitbox = AABB(
                        position.x - WIND_HALF_WIDTH, position.y - WIND_BOTTOM, position.z - WIND_HALF_WIDTH,
                        position.x + WIND_HALF_WIDTH, position.y - WIND_BOTTOM + WIND_HEIGHT, position.z + WIND_HALF_WIDTH
                    ).inflate(margin)
                    if (hitbox.clip(start, end).isEmpty) continue
                    val robust = uncertainty < WIND_HALF_WIDTH + margin && hitbox.deflate(uncertainty).clip(start, end).isPresent
                    val early = tick > 0 && hitbox.clip(path[tick - 1], start).isPresent
                    val late = tick + 2 < path.size && hitbox.clip(end, path[tick + 2]).isPresent
                    val cost = baseCost + (if (robust) 0 else 6) - (if (early || late) 3 else 0)
                    if (cost >= bestCost || !clearWind(launch.eye, position)) continue
                    val horizontal = direction.horizontalDistance()
                    val throwYaw = if (horizontal < 1e-6) yaw else Math.toDegrees(atan2(-direction.x, direction.z)).toFloat()
                    val pitch = Math.toDegrees(atan2(-direction.y, horizontal)).toFloat()
                    bestCost = cost
                    best = Intercept(delay, Rotation(throwYaw, pitch))
                }
            }
        }
        return best
    }
}
