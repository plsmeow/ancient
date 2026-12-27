package meow.ancient.client.util.pathfinder.elytra

import meow.ancient.client.util.pathfinder.NavigationControls
import meow.ancient.client.util.pathfinder.NavigationMode
import meow.ancient.client.util.pathfinder.PathRenderer
import meow.ancient.client.util.pathfinder.ground.WalkingMode
import meow.ancient.module.modules.other.PathFinderModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import net.minecraft.world.level.levelgen.Heightmap
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal class ElytraFlight(
    private val player: LocalPlayer,
    private val level: ClientLevel,
    private val controls: NavigationControls,
    private val x: Double,
    private val z: Double
) : NavigationMode {
    private val rockets = FlightRockets(player, level)
    private val landing = ElytraLanding(player, level, controls, x, z)
    private val goalColumn = BlockPos.containing(x, 0.0, z)
    private val cruiseHeight = run {
        val targetHeight = if (level.hasChunk(goalColumn.x shr 4, goalColumn.z shr 4)) {
            level.getHeight(Heightmap.Types.MOTION_BLOCKING, goalColumn.x, goalColumn.z) + 4.0
        } else player.y
        maxOf(player.y, minOf(PathFinderModule.cruiseHeight, targetHeight))
    }
    private var finish: WalkingMode? = null
    private var boostRequested = false
    private var launchTicks = 0
    private var airborneTicks = 0
    private var gliding = false
    private var bestDistance = Double.POSITIVE_INFINITY
    private var stalledTicks = 0
    private var detour = 0f

    override fun tick(): String? {
        val dx = x - player.x
        val dz = z - player.z
        val distance = hypot(dx, dz)
        finish?.let { return it.tick() }
        if (player.onGround() && (gliding || distance <= 3.0)) {
            if (distance > 12.0) return "Landed before reaching the destination."
            val goal = BlockPos.containing(x, player.y, z)
            if (player.blockPosition() == goal) return "Landed at the destination."
            finish = WalkingMode(player, level, controls, goal, horizontalOnly = true)
            return null
        }
        if (!level.worldBorder.isWithinBounds(x, z)) return "Destination is outside the world border."
        if (!LivingEntity.canGlideUsing(player.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST)) {
            return "Equip a usable elytra before flying."
        }
        if (player.isPassenger || player.abilities.flying || player.isInLiquid || player.hasEffect(MobEffects.LEVITATION)) {
            return "Cannot glide while riding, flying, in liquid or levitating."
        }
        val yaw = Math.toDegrees(atan2(-dx, dz)).toFloat()
        if (!player.isFallFlying) {
            if (gliding) return "Gliding ended before reaching the destination."
            return takeOff(yaw)
        }
        gliding = true
        if (landing.approach(distance)) return landing.steer()
        if (distance < bestDistance - 1.0) {
            bestDistance = distance
            stalledTicks = 0
        } else if (++stalledTicks >= 160) return "Elytra flight stopped: no progress toward the destination."

        val velocity = player.deltaMovement
        val speed = velocity.horizontalDistance()
        val range = (speed * 16.0).coerceIn(18.0, 40.0).coerceAtMost(distance + 2.0)
        val climb = !clear(yaw, 7f, range) || speed > 0.3 && !clear(
            Math.toDegrees(atan2(-velocity.x, velocity.z)).toFloat(),
            Math.toDegrees(atan2(-velocity.y, speed)).toFloat(), range * 0.6
        )
        val heightError = cruiseHeight - player.y - velocity.y * 6.0
        var pitch = when {
            climb -> -30f
            distance < 15.0 && speed > 0.6 -> -6f
            else -> (-heightError * 1.6).coerceIn(-42.0, 16.0).toFloat()
        }
        val probe = range.coerceAtMost(18.0)
        when {
            clear(yaw, pitch, probe) -> detour = 0f
            clear(yaw, 0f, probe) -> {
                detour = 0f
                pitch = 0f
            }
            detour == 0f || !clear(yaw + detour, pitch, probe) -> {
                detour = DETOURS.firstOrNull { clear(yaw + it, pitch, probe) }
                    ?: return "Elytra flight stopped: no clear route ahead."
            }
        }
        val aligned = controls.turn(yaw + detour, pitch)
        val needsBoost = speed < 0.6 || climb && velocity.y < 0.4 ||
            distance > 20.0 && (speed < 1.15 || heightError > 8.0 && velocity.y < 0.3)
        boostRequested = aligned && needsBoost
        return null
    }

    fun applyBoost(): String? {
        if (!boostRequested) return null
        boostRequested = false
        return if (player.isFallFlying) rockets.boost() else null
    }

    override fun render() {
        finish?.let { return it.render() }
        val points = ArrayList<Vec3>(6)
        var position = player.position()
        var velocity = player.deltaMovement
        val rotation = controls.flightRotation()
        val pitch = Math.toRadians(rotation.pitch.toDouble())
        val look = Entity.calculateViewVector(rotation.pitch, rotation.yaw)
        val horizontalLook = hypot(look.x, look.z)
        val cosPitchSquared = cos(pitch) * cos(pitch)
        for (tick in 0 until 6) {
            val gravity = if (velocity.y <= 0.0 && player.hasEffect(MobEffects.SLOW_FALLING)) player.gravity.coerceAtMost(0.01) else player.gravity
            val horizontalSpeed = velocity.horizontalDistance()
            var next = velocity.add(0.0, gravity * (-1.0 + cosPitchSquared * 0.75), 0.0)
            if (next.y < 0.0 && horizontalLook > 0.0) {
                val lift = next.y * -0.1 * cosPitchSquared
                next = next.add(look.x * lift / horizontalLook, lift, look.z * lift / horizontalLook)
            }
            if (rotation.pitch < 0f && horizontalLook > 0.0) {
                val lift = horizontalSpeed * -sin(pitch) * 0.04
                next = next.add(-look.x * lift / horizontalLook, lift * 3.2, -look.z * lift / horizontalLook)
            }
            if (horizontalLook > 0.0) {
                next = next.add(
                    (look.x / horizontalLook * horizontalSpeed - next.x) * 0.1,
                    0.0,
                    (look.z / horizontalLook * horizontalSpeed - next.z) * 0.1
                )
            }
            next = next.multiply(0.99, 0.98, 0.99)
            val moved = position.add(next)
            val box = player.boundingBox.move(moved.subtract(player.position()))
            if (!level.noBlockCollision(player, box) || !level.worldBorder.isWithinBounds(box)) break
            position = moved
            velocity = next
            points.add(position)
        }
        PathRenderer.flight(player.position(), points)
    }

    override fun stop() {
        finish?.stop()
    }

    private fun takeOff(yaw: Float): String? {
        if (++launchTicks > 60) return "Elytra takeoff timed out."
        if (player.onGround() && airborneTicks > 0) return "Elytra takeoff failed. Try an open area."
        if (player.onClimbable()) return "Move away from the climbable block before taking off."
        rockets.checkReady()?.let { return it }
        val aligned = controls.turn(yaw, -45f)
        if (player.onGround()) {
            if (!level.noBlockCollision(player, player.boundingBox.expandTowards(0.0, 1.3, 0.0)) ||
                !clear(yaw, -45f, 14.0)) return "Not enough clear space for elytra takeoff."
            controls.jump = aligned && !player.lastSentInput.jump()
        } else {
            airborneTicks++
            val delay = if (player.abilities.mayfly) 8 else 2
            controls.jump = airborneTicks >= delay && !player.lastSentInput.jump()
        }
        return null
    }

    private fun clear(yaw: Float, pitch: Float, distance: Double): Boolean {
        val step = Vec3.directionFromRotation(pitch, yaw).scale(2.0)
        var box = player.boundingBox.inflate(0.2, 0.0, 0.2).expandTowards(step)
        var travelled = 0.0
        while (travelled < distance) {
            if (!level.noBlockCollision(player, box) || !level.worldBorder.isWithinBounds(box)) return false
            box = box.move(step)
            travelled += 2.0
        }
        return true
    }

    private companion object {
        val DETOURS = floatArrayOf(35f, -35f, 70f, -70f, 105f, -105f)
    }
}
