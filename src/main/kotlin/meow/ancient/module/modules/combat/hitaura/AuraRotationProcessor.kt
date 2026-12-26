package meow.ancient.module.modules.combat.hitaura

import meow.ancient.client.extensions.box
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.combat.AuraMotionPrediction
import meow.ancient.client.util.movement.MoveUtil.movementDown
import meow.ancient.client.util.rotation.*
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.combat.TpAuraModule
import meow.ancient.module.modules.combat.HitAuraModule.AimPointMode
import meow.ancient.module.modules.combat.HitAuraModule.RotationMode
import meow.ancient.module.modules.combat.hitaura.rotation.RotationStrategy
import meow.ancient.module.modules.combat.hitaura.rotation.impl.*
import net.minecraft.client.player.LocalPlayer
import net.minecraft.util.Mth
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.hypot

class AuraRotationProcessor {
    private class AimSession(val player: LocalPlayer, val mode: RotationMode) {
        var returning = false
        var returnTurn: HumanizedTurn? = null
        var moveFix = MoveFixMode.SILENT
        var gcd = true
        var speed = 75f
    }

    private var aimSession: AimSession? = null
    private var tickCounter: Int = 0
    private var previousMode: RotationMode? = null
    private var previousClientLook = false
    private var lazyTarget: LivingEntity? = null
    private val lazyPoint = AuraAimGeometry.LazyAim()
    private val targetMotion = AuraMotionPrediction()
    private val humanized = HumanizedRotation()
    private val humanizeV2 = HumanizedRotation(wholeGesture = true)
    private val slothTest = SlothTestRotation()

    private val strategies: Map<RotationMode, RotationStrategy> = mapOf(
        RotationMode.VANILLA to VanillaRotation(),
        RotationMode.SNAP to SnapRotation(),
        RotationMode.TEST to TestRotation(),
        RotationMode.TEST2 to Test2Rotation(),
        RotationMode.NO_ROT to NoRotRotation(),
        RotationMode.FUNTIME to FuntimeRotation(),
        RotationMode.GRIM_1204 to Grim1204Rotation(),
        RotationMode.GRIM_FUN to GrimFunRotation(),
        RotationMode.NEURO to NeuroRotation(),
        RotationMode.HUMANIZED to humanized,
        RotationMode.HUMANIZE_V2 to humanizeV2,
        RotationMode.SLOTH_TEST to slothTest
    )

    fun getStrategy(mode: RotationMode): RotationStrategy {
        return strategies[mode] ?: strategies.getValue(RotationMode.VANILLA)
    }

    fun reset() {
        release()
        tickCounter = 0
        previousMode = null
        previousClientLook = false
        clearLazyPoint()
        targetMotion.clear()
        strategies.values.forEach(RotationStrategy::reset)
    }

    fun prepareHumanized(mode: RotationMode): Boolean = (getStrategy(mode) as? HumanizedRotation)?.prepare() ?: true

    private fun clearGestures() {
        humanized.clearGesture()
        humanizeV2.clearGesture()
        slothTest.reset()
    }

    private fun clearLazyPoint() {
        lazyTarget = null
        lazyPoint.reset()
    }

    fun beginReturn(reverse: Boolean) {
        clearLazyPoint()
        clearGestures()
        getStrategy(RotationMode.GRIM_1204).reset()
        if (reverse) aimSession?.returning = true else release()
    }

    fun tickReturn(reverse: Boolean) {
        val session = aimSession?.takeIf { it.returning } ?: return
        val player = session.player
        if (!reverse || mc.player !== player || player.isDeadOrDying || player.isSpectator ||
            RotationManager.rotationOwner != HitAuraModule.name || !ActionCoordinator.canAct(HitAuraModule)
        ) {
            release()
            return
        }
        val current = RotationManager.getServerRotation()
        val goal = Rotation(player.yRot, player.xRot).normalizeTo(current)
        val distance = current.angleTo(goal)
        val tolerance = if (session.gcd) maxOf(0.01f, GCDUtil.getGCD() * 0.75f) else 0.01f
        if (distance <= tolerance) {
            release()
            getStrategy(session.mode).reset()
            return
        }
        val candidate = when (session.mode) {
            RotationMode.HUMANIZED, RotationMode.HUMANIZE_V2 -> {
                val strategy = getStrategy(session.mode) as HumanizedRotation
                val turn = session.returnTurn ?: strategy.createTurn(current, goal).also { session.returnTurn = it }
                turn?.advance(goal)
            }
            RotationMode.NEURO -> (getStrategy(session.mode) as NeuroRotation).stepReturn(current, goal)
            else -> null
        }
        val rotation = candidate?.takeIf { it.angleTo(goal) + tolerance < distance } ?: run {
            val step = minOf(distance, session.speed * 0.45f, maxOf(3f, distance * 0.65f))
            val scale = step / distance
            Rotation(current.yaw + (goal.yaw - current.yaw) * scale, current.pitch + (goal.pitch - current.pitch) * scale)
        }
        RotationManager.setRotation(rotation, session.moveFix, session.gcd, keepTicks = 0)
    }

    private fun release() {
        aimSession = null
        if (RotationManager.rotationOwner == HitAuraModule.name) RotationManager.resetImmediate()
    }

    private fun setCamera(player: LocalPlayer, rotation: Rotation, gcd: Boolean) {
        val current = Rotation(player.yRot, player.xRot)
        val look = if (gcd) GCDUtil.applyGCD(rotation, current) else rotation.normalizeTo(current)
        player.yRot = look.yaw
        player.xRot = look.pitch
    }

    fun processRotation(
        target: LivingEntity,
        rotationMode: RotationMode,
        aimPointMode: AimPointMode,
        rotationSpeed: Float,
        gcdEnabled: Boolean,
        moveFixMode: MoveFixMode,
        shouldSnapNow: Boolean,
        clientLook: Boolean,
        overrideAimPoint: Vec3? = null,
        visibilityRange: Double = HitAuraModule.attackRange + HitAuraModule.aimRange,
        ticksToAttack: Int = Int.MAX_VALUE
    ): Rotation {
        val player = mc.player ?: return RotationManager.getServerRotation()
        val active = aimSession
        if (active != null && (clientLook || active.player !== player || active.mode != rotationMode)) {
            release()
        }
        val currentRot = if (clientLook) Rotation(player.yRot, player.xRot) else RotationManager.getServerRotation()
        if (previousClientLook != clientLook) {
            clearGestures()
            clearLazyPoint()
            previousClientLook = clientLook
        }
        if (clientLook && RotationManager.isActive() && RotationManager.rotationOwner != HitAuraModule.name) return currentRot
        tickCounter++
        if (previousMode != rotationMode) {
            clearLazyPoint()
            clearGestures()
            if (previousMode == RotationMode.NEURO || rotationMode == RotationMode.NEURO) {
                getStrategy(RotationMode.NEURO).reset()
            }
            if (previousMode == RotationMode.GRIM_1204 || rotationMode == RotationMode.GRIM_1204) {
                getStrategy(RotationMode.GRIM_1204).reset()
            }
            previousMode = rotationMode
        }

        val strategy = getStrategy(rotationMode)
        if (strategy is Grim1204Rotation) strategy.reset()
        val lazy = aimPointMode == AimPointMode.LAZY
        if (!lazy || lazyTarget !== target) clearLazyPoint()
        val range = if (!lazy || visibilityRange.isFinite()) visibilityRange
            else player.eyePosition.distanceTo(target.boundingBox.center) + 2.0
        val checkWalls = (lazy || overrideAimPoint == null) && HitAuraModule.wallCheck && TpAuraModule.getRenderPosition(target) == null
        fun resolvePoint(preferred: Vec3): Vec3? =
            if (checkWalls) RayTraceUtil.findVisiblePoint(target, range, preferred) else preferred
        fun apply(rotation: Rotation): Rotation {
            val quantize = gcdEnabled && strategy !== slothTest
            if (clientLook) {
                if (RotationManager.rotationOwner == HitAuraModule.name) RotationManager.resetImmediate()
                setCamera(player, rotation, quantize)
                return Rotation(player.yRot, player.xRot)
            }
            val session = aimSession ?: AimSession(player, rotationMode).also { aimSession = it }
            session.returning = false
            session.returnTurn = null
            session.gcd = gcdEnabled
            session.moveFix = moveFixMode
            session.speed = rotationSpeed
            RotationManager.setRotation(rotation, moveFixMode, quantize, strategy.keepTicks, rotationSpeed.coerceAtLeast(40f))
            return RotationManager.getServerRotation()
        }

        fun holdLazy(): Rotation {
            if (strategy is HumanizedRotation) strategy.clearGesture()
            if (strategy is Grim1204Rotation) {
                strategy.calculate(currentRot, currentRot, 0f, 0f, 0f, target, rotationSpeed, tickCounter)
                return currentRot
            }
            if (strategy is NeuroRotation) strategy.calculateNeuro(currentRot, target, target.boundingBox.center)
            return if (rotationMode == RotationMode.NO_ROT && !player.isFallFlying) currentRot else apply(currentRot)
        }

        val approach = if (strategy is HumanizedRotation && moveFixMode == MoveFixMode.TARGET && !clientLook &&
            player.onGround() && overrideAimPoint == null && target.deltaMovement.horizontalDistanceSqr() < 0.0025 &&
            target.position().distanceToSqr(target.xOld, target.y, target.zOld) < 0.0025 &&
            mc.options.keyUp.movementDown && !mc.options.keyDown.movementDown &&
            !mc.options.keyLeft.movementDown && !mc.options.keyRight.movementDown
        ) AuraAimGeometry.Approach(target.boundingBox, player.eyePosition, player.deltaMovement, HitAuraModule.attackRange)
        else null
        val lazyEyes = if (lazy && strategy === humanizeV2 && approach == null && overrideAimPoint == null) {
            lazyPoint.predictEyes(player.eyePosition, target.boundingBox, player.tickCount)
        } else player.eyePosition
        val lazyRange = if (lazy && strategy === humanizeV2) {
            AuraAimGeometry.lazyRange(target.boundingBox, lazyEyes, HitAuraModule.attackRange, range)
        } else range
        var lazyOnTarget = false
        val lazyAim = if (lazy) {
            lazyTarget = target
            val eyes = lazyEyes
            val box = target.boundingBox
            lazyOnTarget = strategy !== slothTest &&
                RayTraceUtil.isLookingAtEntity(target, currentRot, lazyRange, throughWalls = !checkWalls, eyes = eyes) &&
                approach?.canHold(currentRot) != false
            val tolerance = if (gcdEnabled) maxOf(1f, GCDUtil.getGCD()) else 1f
            lazyPoint.select(eyes, box, currentRot, lazyOnTarget, tolerance, keepMovingPoint = strategy === humanizeV2) { point ->
                resolvePoint(approach?.preferred(point) ?: point) ?: run {
                    beginReturn(HitAuraModule.reverseRotate)
                    return currentRot
                }
            } ?: return holdLazy()
        } else null

        if (strategy is NeuroRotation) {
            val point = lazyAim ?: resolvePoint(overrideAimPoint ?: target.boundingBox.center)
            if (point == null) {
                beginReturn(HitAuraModule.reverseRotate)
                return currentRot
            }
            return strategy.calculateNeuro(currentRot, target, point)?.let(::apply) ?: currentRot
        }

        if (!strategy.shouldUpdateRotation(shouldSnapNow)) {
            return currentRot
        }
        var aimEyes = lazyEyes
        var aimBox = target.box
        if (rotationMode == RotationMode.VANILLA && overrideAimPoint == null && !lazy) {
            targetMotion.update(target, player.tickCount)
            aimBox = targetMotion.predict(target, 1.0).box
            if (!player.onGround() && !player.isFallFlying && !player.isInLiquid) {
                val level = mc.level
                if (level != null) {
                    val movement = player.deltaMovement
                    val collisions = level.getEntityCollisions(player, player.boundingBox.expandTowards(movement))
                    val allowed = Entity.collideBoundingBox(player, movement, player.boundingBox, level, collisions)
                    aimEyes = aimEyes.add(allowed)
                }
            }
        }
        val aimPoint = lazyAim ?: resolvePoint(overrideAimPoint ?: AuraAimGeometry.point(aimEyes, aimBox, aimPointMode)) ?: run {
            beginReturn(HitAuraModule.reverseRotate)
            return currentRot
        }
        val idealRotation = RotationUtil.getRotationToVec(aimPoint, aimEyes).normalizeTo(currentRot)
        if (strategy === slothTest) {
            return apply(slothTest.calculateRotation(currentRot, idealRotation, target, ticksToAttack, gcdEnabled))
        }

        val dYaw = Mth.wrapDegrees(idealRotation.yaw - currentRot.yaw)
        val dPitch = idealRotation.pitch - currentRot.pitch
        val totalAngle = hypot(dYaw, dPitch)
        if (strategy !is Grim1204Rotation && strategy !is HumanizedRotation && totalAngle <= 0.01f) {
            return apply(currentRot)
        }

        val steppedRotation = strategy.calculate(
            current = currentRot,
            ideal = idealRotation,
            deltaYaw = dYaw,
            deltaPitch = dPitch,
            totalAngle = totalAngle,
            target = target,
            speed = rotationSpeed,
            tickCounter = tickCounter
        )

        // Grim's prepared aim is quantized and sent by AttackExecutor immediately before the hit.
        if (strategy is Grim1204Rotation) return currentRot

        val adjusted = if (lazy && strategy === humanizeV2) {
            AuraAimGeometry.trackLazy(target.boundingBox, aimEyes, currentRot, steppedRotation, lazyOnTarget,
                lazyPoint, lazyRange)
        } else steppedRotation
        return apply(approach?.adjust(currentRot, adjusted, aimPoint, strategy === humanizeV2) ?: adjusted)
    }

    fun isAimedAtTarget(target: LivingEntity, maxAngleError: Float = 28.0f, overrideAimPoint: Vec3? = null): Boolean {
        val currentRot = RotationManager.getServerRotation()
        val eyePos = mc.player?.eyePosition ?: return false
        val aimTarget = overrideAimPoint ?: RotationUtil.getNearestPoint(eyePos, target.box)
        val neededRot = RotationUtil.getRotationToVec(aimTarget)
        val yawError = abs(Mth.wrapDegrees(neededRot.yaw - currentRot.yaw))
        val pitchError = abs(neededRot.pitch - currentRot.pitch)
        return yawError <= maxAngleError && pitchError <= (maxAngleError * 1.35f)
    }

}
