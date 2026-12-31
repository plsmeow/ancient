package meow.ancient.module.modules.movement

import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.util.pathfinder.NavigationManager
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.movement.MoveUtil.movementDown
import meow.ancient.client.gui.material.M3Theme
import meow.ancient.client.util.movement.EntityExtrapolation
import meow.ancient.client.util.movement.HvhTargetPredict
import meow.ancient.client.util.movement.MoveUtil
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.movement.grimnew.GRIM_NEW
import meow.ancient.module.modules.movement.grimnew.GrimNewMode
import meow.ancient.module.modules.movement.grimnew.MovementHooks.SPEED
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.player.LocalPlayer
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.vehicle.boat.AbstractBoat
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object SpeedModule : Module(
    name = "Speed",
    category = MOVEMENT
) {
    private val modeSetting = mode(
        name = "Mode",
        value = "Contact",
        modes = listOf("Contact", "Vulcan", "Vanilla", "NCP", GRIM_NEW)
    )
    val mode by modeSetting

    private val grimSpeed by number("Grim Speed", 37.0, 6.0, 120.0, 0.5, unit = "BPS", isVisible = { modeSetting.isMode(GRIM_NEW) })
    private val autoJump by boolean("AutoJump", true) { modeSetting.isMode(GRIM_NEW) }
    private val grimNew = GrimNewMode(this, modeSetting, SPEED, { NavigationManager.steering }) {
        SPEED.speedBps = grimSpeed.toFloat()
        SPEED.autoJump = autoJump
    }

    val boost by number("Boost", 8.0, 1.0, 20.0, 0.1, 1, isVisible = { mode == "Contact" })
    val targetRange by number("Target Range", 3.0, 0.5, 10.0, 0.1, 1, isVisible = { mode == "Contact" })
    val contactRange by number("Contact Range", 0.5, 0.1, 2.0, 0.1, 1, isVisible = { mode == "Contact" })
    val playersOnly by boolean("Players Only", true, isVisible = { mode == "Contact" })
    val contactOnlyWhileMoving by boolean("Only While Moving", true, isVisible = { mode == "Contact" })
    val onlyWithAura by boolean("Only With Aura", false, isVisible = { mode == "Contact" })
    val predict by boolean("Predict", true, isVisible = { mode == "Contact" })
    val predictStrength by number("Predict", 2.0, 0.1, 10.0, 0.1, 1, isVisible = { mode == "Contact" && predict })

    val vulcanOnlyWhileMoving by boolean("Only While Moving", true, isVisible = { mode == "Vulcan" })


    val vanillaSpeed by number("Speed", 1.18, 1.05, 20.0, 0.05, 2, isVisible = { mode == "Vanilla" })
    val targetMode by mode("Target", "Off", listOf("Off", "Default", "Circle"), isVisible = { mode == "Vanilla" })
    val hvhPredictMode by mode("Predict Mode", "Simple", listOf("Simple", "Extrapolation"), isVisible = { mode == "Vanilla" && targetMode != "Off" })
    val hvhPredictStrength by number("Predict", 4.0, 0.5, 20.0, 0.1, 1, isVisible = { mode == "Vanilla" && targetMode != "Off" })
    val hvhRender by boolean("Render Predict", true, isVisible = { mode == "Vanilla" && targetMode != "Off" })
    val leave by boolean("Leave", false, isVisible = { mode == "Vanilla" && targetMode == "Default" })
    val leaveDistance by number("Leave Dist", 8.0, 4.0, 20.0, 0.5, 1, unit = "b", isVisible = { mode == "Vanilla" && targetMode == "Default" && leave })
    val attackDistance by number("Attack Dist", 4.0, 1.0, 6.0, 0.1, 1, unit = "b", isVisible = { mode == "Vanilla" && targetMode == "Default" && leave })
    val circleRadius by number("Circle Radius", 3.0, 1.0, 6.0, 0.1, 1, unit = "b", isVisible = { mode == "Vanilla" && targetMode == "Circle" })

    val ncpSpeed by number("Base Speed", 0.36, 0.1, 1.0, 0.01, 2, isVisible = { mode == "NCP" })
    val ncpSpeed1 by number("Speed I", 0.36, 0.1, 1.0, 0.01, 2, isVisible = { mode == "NCP" })
    val ncpSpeed2 by number("Speed II", 0.42, 0.1, 1.0, 0.01, 2, isVisible = { mode == "NCP" })
    val ncpSpeed3 by number("Speed III", 0.47, 0.1, 1.0, 0.01, 2, isVisible = { mode == "NCP" })
    val ncpSpeed4 by number("Speed IV", 0.53, 0.1, 1.0, 0.01, 2, isVisible = { mode == "NCP" })
    val ncpTarget by boolean("HvH Target", false, isVisible = { mode == "NCP" })
    val ncpPredictStrength by number("Predict", 4.0, 0.5, 20.0, 0.1, 1, isVisible = { mode == "NCP" && ncpTarget })

    private const val VANILLA_DEFAULT_SPEED = 0.2873
    private const val HVH_TARGET_ZONE = 0.6
    private const val CIRCLE_WALL_SWITCH_TICKS = 8

    private var lastHvhTarget: LivingEntity? = null
    private var renderTarget: LivingEntity? = null
    private var renderPredicted: Vec3? = null
    private var renderLeaveTarget: Vec3? = null
    private var renderRegistered = false
    private var circleDirection = 1
    private var lastCircleInput = 0
    private var circleSwitchCooldown = 0

    private val extrapolator = EntityExtrapolation()

    fun targetSearchRange(): Double =
        if (isEnabled() && ((mode == "Vanilla" && targetMode != "Off") || (mode == "NCP" && ncpTarget))) {
            Double.POSITIVE_INFINITY
        } else {
            0.0
        }

    override fun onEnable() {
        super.onEnable()
        grimNew.sync()
        if (!renderRegistered) {
            LevelRenderEvents.BEFORE_GIZMOS.register { _ ->
                if (!isEnabled() || !inGame || mode != "Vanilla" || targetMode == "Off" || !hvhRender) return@register
                val target = renderTarget ?: return@register
                val predicted = renderPredicted ?: return@register
                if (!target.isAlive) return@register

                val player = mc.player ?: return@register
                val palette = M3Theme.current
                val predictColor = palette.primary.alpha(200)
                val halfWidth = target.bbWidth / 2.0
                val hitbox = AABB(
                    predicted.x - halfWidth, predicted.y, predicted.z - halfWidth,
                    predicted.x + halfWidth, predicted.y + target.bbHeight, predicted.z + halfWidth
                )

                val boxStyle = GizmoStyle.stroke(predictColor.argb, 2.0f)
                Gizmos.cuboid(hitbox, boxStyle)
                Gizmos.line(player.position(), predicted, predictColor.argb, 2.0f)

                val leavePos = renderLeaveTarget
                if (leavePos != null) {
                    val leaveColor = palette.tertiary.alpha(220)
                    val leaveBox = AABB(
                        leavePos.x - 0.3, leavePos.y - 0.3, leavePos.z - 0.3,
                        leavePos.x + 0.3, leavePos.y + 0.3, leavePos.z + 0.3
                    )
                    val leaveStyle = GizmoStyle.stroke(leaveColor.argb, 2.0f)
                    Gizmos.cuboid(leaveBox, leaveStyle)
                    Gizmos.line(player.position(), leavePos, leaveColor.argb, 2.0f)
                }
            }
            renderRegistered = true
        }
    }

    override fun onDisable() {
        grimNew.sync()
        HvhTargetPredict.reset(lastHvhTarget)
        lastHvhTarget = null
        renderTarget = null
        renderPredicted = null
        renderLeaveTarget = null
        circleDirection = 1
        lastCircleInput = 0
        circleSwitchCooldown = 0
        extrapolator.clear()

        super.onDisable()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!inGame || NavigationManager.steering || modeSetting.isMode(GRIM_NEW)) return
        when (mode) {
            "Vulcan" -> handleVulcan()
            "Vanilla" -> handleVanilla()
            "NCP" -> handleNcp()
            else -> handleContact()
        }
    }

    private fun handleVanilla() {
        val player = mc.player ?: return

        var speed = vanillaSpeed * VANILLA_DEFAULT_SPEED
        val speedEffect = player.getEffect(MobEffects.SPEED)
        if (speedEffect != null) {
            val value = (speedEffect.amplifier + 1) * 0.205
            speed += speed * value
        }

        renderTarget = null
        renderPredicted = null
        renderLeaveTarget = null
        val target = if (HitAuraModule.isEnabled()) {
            HitAuraModule.currentTarget?.takeIf { it.isAlive && !it.isRemoved }
        } else null

        if (targetMode == "Circle" && target != null) {
            resetTargetPrediction(target)
            handleCircle(player, target, predictedTargetPosition(target), speed)
            return
        }

        if (!MoveUtil.isMoving()) return

        if (targetMode == "Default" && target != null) {
            resetTargetPrediction(target)
            val toTarget = target.position().subtract(player.position())
            val horizontalDistSq = toTarget.x * toTarget.x + toTarget.z * toTarget.z
            val targetPos = predictedTargetPosition(target)
            val cooldownReady = player.getAttackStrengthScale(0.5f) >= 0.92f

            if (leave && !cooldownReady) {
                val desiredDist = leaveDistance
                if (horizontalDistSq < desiredDist * desiredDist) {
                    val fromTarget = player.position().subtract(targetPos)
                    val dir = getDirectionToPoint(Vec3.ZERO, Vec3(fromTarget.x, 0.0, fromTarget.z), speed)
                    player.deltaMovement = Vec3(dir[0], player.deltaMovement.y, dir[1])
                    renderTarget = target
                    renderPredicted = targetPos
                    val len = hypot(fromTarget.x, fromTarget.z)
                    renderLeaveTarget = if (len < 1.0e-6) targetPos else {
                        val k = desiredDist / len
                        Vec3(targetPos.x - fromTarget.x * k, targetPos.y, targetPos.z - fromTarget.z * k)
                    }
                    return
                }
            } else if (leave) {
                val desiredDist = attackDistance
                if (horizontalDistSq > desiredDist * desiredDist) {
                    val dir = getDirectionToPoint(player.position(), targetPos, speed)
                    player.deltaMovement = Vec3(dir[0], player.deltaMovement.y, dir[1])
                    renderTarget = target
                    renderPredicted = targetPos
                    val pdx = targetPos.x - player.x
                    val pdz = targetPos.z - player.z
                    val plen = hypot(pdx, pdz)
                    renderLeaveTarget = if (plen < 1.0e-6) player.position() else {
                        val k = desiredDist / plen
                        Vec3(player.x + pdx * k, player.y, player.z + pdz * k)
                    }
                    return
                }
                player.deltaMovement = Vec3(0.0, player.deltaMovement.y, 0.0)
                renderTarget = target
                renderPredicted = targetPos
                renderLeaveTarget = null
                return
            }

            val dx = targetPos.x - player.x
            val dz = targetPos.z - player.z
            val distToPoint = sqrt(dx * dx + dz * dz)

            if (distToPoint <= HVH_TARGET_ZONE) {
                player.deltaMovement = Vec3(0.0, player.deltaMovement.y, 0.0)
            } else {
                val moveSpeed = min(speed, distToPoint)
                val dir = getDirectionToPoint(player.position(), targetPos, moveSpeed)
                player.deltaMovement = Vec3(dir[0], player.deltaMovement.y, dir[1])
            }

            renderTarget = target
            renderPredicted = targetPos
            renderLeaveTarget = null
            return
        }

        MoveUtil.setSpeed(speed)
        renderTarget = null
        renderPredicted = null
        renderLeaveTarget = null
    }

    private fun resetTargetPrediction(target: LivingEntity) {
        if (lastHvhTarget != null && lastHvhTarget !== target) {
            HvhTargetPredict.reset(lastHvhTarget)
            extrapolator.clear()
            circleDirection = 1
            lastCircleInput = 0
            circleSwitchCooldown = 0
        }
        lastHvhTarget = target
    }

    private fun predictedTargetPosition(target: LivingEntity): Vec3 {
        return if (hvhPredictMode == "Extrapolation") {
            extrapolator.update(target)
            extrapolator.getExtrapolatedPos(target, hvhPredictStrength.toFloat(), false)
        } else {
            HvhTargetPredict.predict(target, hvhPredictStrength)
        }
    }

    private fun handleCircle(player: LocalPlayer, target: LivingEntity, targetPos: Vec3, speed: Double) {
        val dx = player.x - targetPos.x
        val dz = player.z - targetPos.z
        var angle = Math.atan2(dz, dx)
        val angularStep = speed / circleRadius

        val inputDirection = when {
            mc.options.keyLeft.movementDown == mc.options.keyRight.movementDown -> 0
            mc.options.keyLeft.movementDown -> 1
            else -> -1
        }
        if (inputDirection != 0 && inputDirection != lastCircleInput) {
            circleDirection = inputDirection
            circleSwitchCooldown = CIRCLE_WALL_SWITCH_TICKS
        }
        lastCircleInput = inputDirection

        if (circleSwitchCooldown > 0) circleSwitchCooldown--
        if (player.horizontalCollision && circleSwitchCooldown <= 0) {
            circleDirection = -circleDirection
            circleSwitchCooldown = CIRCLE_WALL_SWITCH_TICKS
        }

        angle += circleDirection * angularStep
        val destinationX = targetPos.x + cos(angle) * circleRadius
        val destinationZ = targetPos.z + sin(angle) * circleRadius
        val moveX = destinationX - player.x
        val moveZ = destinationZ - player.z
        val distance = hypot(moveX, moveZ)
        val moveSpeed = min(speed, distance)
        player.deltaMovement = if (moveSpeed < 1.0e-6) {
            Vec3(0.0, player.deltaMovement.y, 0.0)
        } else {
            Vec3(moveX / distance * moveSpeed, player.deltaMovement.y, moveZ / distance * moveSpeed)
        }

        renderTarget = target
        renderPredicted = targetPos
        renderLeaveTarget = null
    }

    private fun handleVulcan() {
        val player = mc.player ?: return
        if (vulcanOnlyWhileMoving && !MoveUtil.isMoving()) return
        if (!player.onGround() || player.horizontalCollision) return
        if (mc.options.keyJump.movementDown) return

        player.jumpFromGround()
        player.deltaMovement = Vec3(player.deltaMovement.x, 0.1, player.deltaMovement.z)
        MoveUtil.setSpeed(0.40)
    }


    private fun handleNcp() {
        val player = mc.player ?: return

        var applied = ncpSpeed.toFloat() * 0.68f
        val speedEffect = player.getEffect(MobEffects.SPEED)
        if (speedEffect != null) {
            applied = when (speedEffect.amplifier.coerceIn(0, 3)) {
                0 -> ncpSpeed1.toFloat()
                1 -> ncpSpeed2.toFloat()
                2 -> ncpSpeed3.toFloat()
                else -> ncpSpeed4.toFloat()
            }
        }

        if (player.hasEffect(MobEffects.SLOWNESS)) {
            applied *= 0.835f
        }

        if (!player.onGround()) {
            applied *= 1.435f
        }

        if (ncpTarget) {
            val target = HitAuraModule.currentTarget
            if (HitAuraModule.isEnabled() && target != null) {
                if (lastHvhTarget != null && lastHvhTarget !== target) {
                    HvhTargetPredict.reset(lastHvhTarget)
                }
                lastHvhTarget = target

                val targetPos = HvhTargetPredict.predict(target, ncpPredictStrength)
                val dx = targetPos.x - player.x
                val dz = targetPos.z - player.z
                val distToPoint = sqrt(dx * dx + dz * dz)

                if (distToPoint <= HVH_TARGET_ZONE) {
                    player.deltaMovement = Vec3(0.0, player.deltaMovement.y, 0.0)
                } else {
                    val moveSpeed = min(applied.toDouble(), distToPoint)
                    val dir = getDirectionToPoint(player.position(), targetPos, moveSpeed)
                    player.deltaMovement = Vec3(dir[0], player.deltaMovement.y, dir[1])
                }
                return
            }
        }

        MoveUtil.setSpeed(applied.toDouble())
    }

    private fun handleContact() {
        val player = mc.player ?: return
        val level = mc.level ?: return

        val auraTarget = if (onlyWithAura) {
            if (!HitAuraModule.isEnabled()) return
            HitAuraModule.currentTarget ?: return
        } else null

        val contactBox = player.boundingBox.inflate(contactRange)
        var contactCount = 0

        for (entity in level.entitiesForRendering()) {
            if (!isValidTarget(entity, player)) continue
            if (contactBox.intersects(entity.boundingBox)) contactCount++
        }

        if (contactCount <= 0) return
        if (contactOnlyWhileMoving && !MoveUtil.isMoving()) return

        val motionBoost = boost * 0.01 * contactCount
        if (motionBoost <= 0.0) return

        val nearest = if (onlyWithAura && auraTarget != null) auraTarget else findNearestTarget(targetRange, player, level)
        if (nearest == null) return

        var targetPos = nearest.position()
        if (predict) {
            val targetMotion = nearest.deltaMovement
            val horizontalMotionSq = targetMotion.x * targetMotion.x + targetMotion.z * targetMotion.z
            if (horizontalMotionSq > 1.0e-4) {
                targetPos = targetPos.add(targetMotion.x * predictStrength, 0.0, targetMotion.z * predictStrength)
            }
        }

        val direction = getDirectionToPoint(player.position(), targetPos, motionBoost)
        player.deltaMovement = player.deltaMovement.add(direction[0], 0.0, direction[1])
    }

    private fun findNearestTarget(maxRange: Double, player: LocalPlayer, level: net.minecraft.client.multiplayer.ClientLevel): Entity? {
        var nearest: Entity? = null
        var bestDistanceSq = Double.MAX_VALUE
        val maxDistanceSq = maxRange * maxRange

        for (entity in level.entitiesForRendering()) {
            if (!isValidTarget(entity, player)) continue

            val dx = entity.x - player.x
            val dz = entity.z - player.z
            val distanceSq = dx * dx + dz * dz

            if (distanceSq <= maxDistanceSq && distanceSq < bestDistanceSq) {
                bestDistanceSq = distanceSq
                nearest = entity
            }
        }

        return nearest
    }

    private fun isValidTarget(entity: Entity, player: LocalPlayer): Boolean {
        if (entity === player || !entity.isAlive) return false
        if (playersOnly && entity !is Player) return false
        return entity is LivingEntity || entity is AbstractBoat
    }

    private fun getDirectionToPoint(from: Vec3, to: Vec3, speedValue: Double): DoubleArray {
        val dx = to.x - from.x
        val dz = to.z - from.z
        val length = sqrt(dx * dx + dz * dz)
        if (length < 1.0e-6) return doubleArrayOf(0.0, 0.0)
        return doubleArrayOf(dx / length * speedValue, dz / length * speedValue)
    }
}
