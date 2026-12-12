package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.movement.TeleportPath
import meow.ancient.client.util.friend.FriendRepository
import meow.ancient.client.util.target.TargetRepository
import meow.ancient.client.util.other.DamageUtils
import meow.ancient.client.util.rotation.GCDUtil
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.component.DataComponents
import net.minecraft.tags.ItemTags
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import sweetie.evaware.flora.api.Commando
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.min

object SpearKillModule : Module(
    name = "SpearKill",
    category = COMBAT,
    description = "Locks onto target and drives a raised spear towards it"
) {
    val modeSetting = mode("Mode", "Motion", listOf("Motion", "Teleport"))
    val mode by modeSetting

    val retry = boolean("Retry", false)
    val tpBack = boolean("TP Back", false, isVisible = { !retry.value })
    val onlyInstKill = boolean("Only InstKill", false, isVisible = { mode == "Teleport" })

    val teleportTypeSetting = mode("Teleport Type", "Simple", listOf("Simple", "Step", "Vault", "Bypass", "Wind"), isVisible = { mode == "Teleport" })
    val teleportType by teleportTypeSetting

    val stepDistance = number("Step Dist", 4.0, 0.1, 10.0, 0.1, 1, isVisible = { mode == "Teleport" && teleportType == "Step" })
    val bypassPackets = number("Packets", 10.0, 1.0, 50.0, 1.0, 0, isVisible = { mode == "Teleport" && teleportType == "Bypass" })
    val bypassOnGround = boolean("Bypass On Ground", true, isVisible = { mode == "Teleport" && teleportType == "Bypass" })

    val splitSpeed = boolean("Split Speed", false, isVisible = { mode == "Motion" })
    val speed = number("Speed", 8.0, 0.1, 20.0, 0.1, 1, isVisible = { mode == "Motion" && !splitSpeed.value })
    val speedXZ = number("Speed XZ", 8.0, 0.0, 20.0, 0.1, 1, isVisible = { mode == "Motion" && splitSpeed.value })
    val speedY = number("Speed Y", 8.0, 0.0, 20.0, 0.1, 1, isVisible = { mode == "Motion" && splitSpeed.value })

    val silent = boolean("Silent", false)
    val prediction = boolean("Prediction", true)
    val predictionTicks = number("Predict Ticks", 2.0, 0.0, 10.0, 0.1, 1, isVisible = { prediction.value })
    val targets = targets("Targets", setOf("minecraft:player"))


    enum class Phase { Approach, Strike, Return, Finished }

    var target: Entity? = null
        private set
    var targetBox: AABB? = null
        private set
    private var predictionOffset = Vec3.ZERO
    private var usedHand: InteractionHand? = null
    private var lastUseTicks: Int = 0
    private var startPos: Vec3? = null
    private var phase: Phase = Phase.Approach
    private var arrivalTick: Int = 0
    var motion: Vec3? = null
        private set
    private var pendingTeleport: Vec3? = null
    var lockedYaw: Float = 0f
        private set
    var lockedPitch: Float = 0f
        private set
    private val GROUND_Y_OFFSETS = doubleArrayOf(0.0, 1.0, -1.0, 0.5, -0.5, 2.0)
    private val ANGLE_OFFSETS = doubleArrayOf(0.0, 0.35, -0.35, 0.7, -0.7)

    override fun onEnable() {
        reset()
    }

    override fun onDisable() {
        reset()
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) {
        reset()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!inGame) return
        val player = mc.player ?: return

        if (!trackSpearUse()) return

        if (phase == Phase.Return) {
            if (retry.value && (target == null || !targetPresent(target!!))) {
                reset()
                return
            }
            returnToStart()
            return
        }

        if (target != null && !targetPresent(target!!)) {
            if (phase == Phase.Strike && tpBack.value && !retry.value) {
                phase = Phase.Return
                returnToStart()
            } else {
                reset()
            }
            return
        }

        if (target == null) {
            target = findTarget()
        }
        if (target == null) return

        updatePrediction()
        lockAim()

        if (phase == Phase.Strike) {
            if ((retry.value || tpBack.value) && player.tickCount > arrivalTick) {
                phase = Phase.Return
                returnToStart()
            }
            return
        }

        if (phase == Phase.Finished) return

        if (!movementReady()) {
            TeleportPath.cancel(this)
            pendingTeleport = null
            if (motion != null) player.deltaMovement = Vec3.ZERO
            motion = null
            return
        }

        val spear = player.useItem
        when (mode) {
            "Motion" -> {
                val destination = straightStrikePosition(spear)
                if (destination != null) {
                    if (startPos == null && phase == Phase.Approach) startPos = player.position()
                    if (player.position().distanceToSqr(destination) < 0.25) {
                        arrived()
                    } else {
                        moveTowards(destination, straight = isAirborne(player))
                    }
                } else {
                    if (motion != null) player.deltaMovement = Vec3.ZERO
                    motion = null
                }
            }
            "Teleport" -> updateTeleportDestination(spear)
        }
        lockAim()
    }

    fun shouldOverrideMovement(): Boolean {
        if (!isEnabled() || !inGame || mode != "Motion" || motion == null) return false
        return if (phase == Phase.Return) usingSpear() else movementReady()
    }

    private fun isAirborne(player: LocalPlayer): Boolean =
        !player.onGround() || player.abilities.flying || player.isFallFlying

    private fun moveTowards(destination: Vec3, straight: Boolean = false) {
        val player = mc.player ?: return
        val delta = destination.subtract(player.position())
        if (splitSpeed.value) {
            val horizontalDistance = delta.horizontalDistance()
            if (straight) {
                val verticalDistance = abs(delta.y)
                val horizontalScale = if (horizontalDistance > 0.0) speedXZ.value / horizontalDistance else 1.0
                val verticalScale = if (verticalDistance > 0.0) speedY.value / verticalDistance else 1.0
                motion = delta.scale(minOf(1.0, horizontalScale, verticalScale))
            } else {
                val horizontalScale = if (horizontalDistance < 1.0E-6) 0.0 else min(speedXZ.value, horizontalDistance) / horizontalDistance
                motion = Vec3(delta.x * horizontalScale, Mth.clamp(delta.y, -speedY.value, speedY.value), delta.z * horizontalScale)
            }
        } else {
            val distance = delta.length()
            motion = if (distance < 1.0E-6) Vec3.ZERO else delta.scale(min(speed.value, distance) / distance)
        }
        player.deltaMovement = motion ?: Vec3.ZERO
    }

    private fun arrived() {
        val player = mc.player ?: return
        if (motion != null) player.deltaMovement = Vec3.ZERO
        motion = null
        if (phase == Phase.Return) {
            phase = if (retry.value) Phase.Approach else Phase.Finished
            startPos = null
        } else {
            phase = Phase.Strike
            arrivalTick = player.tickCount
        }
    }

    private fun returnToStart() {
        val target = target
        if (target != null && targetPresent(target)) {
            updatePrediction()
            lockAim()
        }
        val currentStart = startPos ?: run {
            reset()
            return
        }
        val player = mc.player ?: return
        if (mode == "Motion") {
            if (player.position().distanceToSqr(currentStart) < 0.25) {
                arrived()
            } else {
                moveTowards(currentStart)
            }
        } else if (!TeleportPath.active(this)) {
            pendingTeleport = currentStart
            if (teleport(currentStart)) pendingTeleport = null
        }
    }

    private fun trackSpearUse(): Boolean {
        if (!usingSpear()) {
            reset()
            return false
        }
        val player = mc.player ?: return false
        val ticks = player.ticksUsingItem
        val hand = player.usedItemHand
        if (usedHand != hand || ticks < lastUseTicks) reset()
        usedHand = hand
        lastUseTicks = ticks
        return true
    }

    private fun usingSpear(): Boolean {
        val player = mc.player ?: return false
        if (!player.isAlive || player.isPassenger) return false
        if (mc.cameraEntity !== player || !player.isUsingItem) return false
        val spear = player.useItem
        val kinetic = spear.get(DataComponents.KINETIC_WEAPON)
        return spear.`is`(ItemTags.SPEARS) && kinetic != null && kinetic.damageConditions().isPresent
    }

    private fun ready(): Boolean {
        val player = mc.player ?: return false
        if (!player.isAlive || player.isPassenger) return false
        if (mc.cameraEntity !== player || !player.isUsingItem) return false
        val spear = player.useItem
        if (!spear.`is`(ItemTags.SPEARS)) return false
        val kinetic = spear.get(DataComponents.KINETIC_WEAPON) ?: return false
        if (kinetic.damageConditions().isEmpty) return false
        val ticks = player.ticksUsingItem
        return ticks >= kinetic.delayTicks() && ticks <= kinetic.computeDamageUseDuration()
    }

    private fun movementReady(): Boolean {
        if (!usingSpear()) return false
        val player = mc.player ?: return false
        val kinetic = player.useItem.get(DataComponents.KINETIC_WEAPON) ?: return false
        val ticks = player.ticksUsingItem
        return ticks >= kinetic.delayTicks() && (retry.value || ticks <= kinetic.computeDamageUseDuration())
    }

    private fun targetPresent(entity: Entity): Boolean {
        val level = mc.level ?: return false
        return entity.level() === level && !entity.isRemoved && entity.isAlive
            && (entity !is LivingEntity || !entity.isDeadOrDying)
    }

    private fun validTarget(entity: Entity): Boolean {
        val player = mc.player ?: return false
        if (entity === player || entity === mc.cameraEntity || !targetPresent(entity)) return false
        if (!targets.isSelected(entity)) return false
        if (FriendRepository.isFriend(entity)) return false
        if (entity is Player && (entity.isCreative || entity.isSpectator)) return false
        return true
    }

    private fun canSelect(entity: Entity): Boolean {
        return validTarget(entity)
    }

    private fun findTarget(): Entity? {
        val level = mc.level ?: return null
        val player = mc.player ?: return null
        var best: Entity? = null
        var bestAngle = Double.MAX_VALUE
        var bestIsTarget = false
        for (entity in level.entitiesForRendering()) {
            if (!canSelect(entity)) continue
            val directionVec = entity.boundingBox.center.subtract(player.eyePosition).normalize()
            val dot = Mth.clamp(player.getViewVector(1f).dot(directionVec), -1.0, 1.0)
            val angle = acos(dot)
            val isTarget = TargetRepository.isTarget(entity)
            if (best == null || (isTarget && !bestIsTarget) || (isTarget == bestIsTarget && angle < bestAngle)) {
                bestAngle = angle
                best = entity
                bestIsTarget = isTarget
            }
        }
        return best
    }

    private fun straightStrikePosition(spear: ItemStack): Vec3? {
        val player = mc.player ?: return null
        val level = mc.level ?: return null
        val box = targetBox ?: return null

        val attackRange = player.getAttackRangeWith(spear)
        val minReach = attackRange.effectiveMinRange(player).toDouble()
        val maxReach = attackRange.effectiveMaxRange(player).toDouble()
        val idealReach = (minReach + maxReach) * 0.5

        val targetCenterX = (box.minX + box.maxX) * 0.5
        val targetCenterZ = (box.minZ + box.maxZ) * 0.5
        val targetCenter = box.center

        val isVault = mode == "Teleport" && teleportType == "Vault"
        if (isVault) {
            val destY = box.maxY + idealReach - player.eyeHeight.toDouble()
            return Vec3(targetCenterX, destY, targetCenterZ)
        }

        val origin = player.position()
        val eyeHeight = player.eyeHeight.toDouble()
        val targetRadius = maxOf(0.1, minOf(box.xsize, box.zsize) * 0.5)

        fun canStrikeFrom(candidate: Vec3): Boolean {
            val body = player.boundingBox.move(candidate.subtract(origin))
            if (body.intersects(box) || !level.noCollision(player, body)) return false

            val eyePos = candidate.add(0.0, eyeHeight, 0.0)
            val hitVec = box.clip(eyePos, targetCenter).orElse(null)
            val distToHit = if (hitVec != null) eyePos.distanceTo(hitVec) else eyePos.distanceTo(targetCenter) - targetRadius
            if (distToHit < minReach || distToHit > maxReach + 0.5) return false

            val rayHit = level.clip(ClipContext(eyePos, targetCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
            return rayHit.type == HitResult.Type.MISS ||
                rayHit.location.distanceToSqr(eyePos) >= eyePos.distanceToSqr(targetCenter) - 0.25
        }

        if (isAirborne(player)) {
            val eye = player.eyePosition
            val hit = box.clip(eye, targetCenter).orElse(null) ?: return null
            val direction = targetCenter.subtract(eye).normalize()
            val distance = eye.distanceTo(hit)
            val ideal = origin.add(direction.scale(distance - idealReach))
            if (canStrikeFrom(ideal)) return ideal

            val outerReach = min(maxReach, distance)
            if (outerReach > idealReach) {
                val outer = origin.add(direction.scale(distance - outerReach))
                if (canStrikeFrom(outer)) return outer
            }
            return null
        }

        val dx = player.x - targetCenterX
        val dz = player.z - targetCenterZ
        val horizDist = Math.hypot(dx, dz)

        val (baseDirX, baseDirZ) = if (horizDist < 1.0E-4) {
            val look = Vec3.directionFromRotation(0f, lockedYaw)
            val lx = -look.x
            val lz = -look.z
            val lDist = Math.hypot(lx, lz)
            if (lDist < 1.0E-4) 1.0 to 0.0 else (lx / lDist) to (lz / lDist)
        } else {
            (dx / horizDist) to (dz / horizDist)
        }

        val horizontalStandoff = targetRadius + idealReach

        val baseDestY = box.minY
        val idealPos = Vec3(targetCenterX + baseDirX * horizontalStandoff, baseDestY, targetCenterZ + baseDirZ * horizontalStandoff)

        for (angle in ANGLE_OFFSETS) {
            val dirX: Double
            val dirZ: Double
            if (angle == 0.0) {
                dirX = baseDirX
                dirZ = baseDirZ
            } else {
                val cosA = kotlin.math.cos(angle)
                val sinA = kotlin.math.sin(angle)
                dirX = baseDirX * cosA - baseDirZ * sinA
                dirZ = baseDirX * sinA + baseDirZ * cosA
            }

            val candX = targetCenterX + dirX * horizontalStandoff
            val candZ = targetCenterZ + dirZ * horizontalStandoff

            for (yOff in GROUND_Y_OFFSETS) {
                val candidate = Vec3(candX, baseDestY + yOff, candZ)
                if (canStrikeFrom(candidate)) return candidate
            }
        }

        return idealPos
    }

    private fun straightTeleportPosition(spear: ItemStack): Vec3? {
        val player = mc.player ?: return null
        val level = mc.level ?: return null
        val box = targetBox ?: return null
        val origin = player.eyePosition
        if (box.contains(origin)) return null

        val position = straightStrikePosition(spear) ?: return null
        val body = player.boundingBox.move(position.subtract(player.position()))
        if (body.intersects(box) || !level.noCollision(player, body)) return null
        if (teleportType == "Vault" && !level.noCollision(player, body.move(0.0, 0.01, 0.0))) return null
        return position
    }

    private fun canInstKill(destination: Vec3): Boolean {
        val targetEntity = target ?: return false
        if (targetEntity !is LivingEntity || !targetPresent(targetEntity) || !ready()) return false
        val player = mc.player ?: return false
        if (targetEntity.mainHandItem.has(DataComponents.DEATH_PROTECTION) || targetEntity.offhandItem.has(DataComponents.DEATH_PROTECTION)) return false

        var origin = player.position()
        var ticksUntilStrike = 1
        if (teleportType == "Vault") {
            origin = Vec3(destination.x, origin.y + 129.0, destination.z)
            ticksUntilStrike = 3
        }
        var movement = destination.subtract(origin)
        if (teleportType == "Step") {
            val distance = movement.length()
            ticksUntilStrike = maxOf(1, ceil(distance / stepDistance.value).toInt())
            movement = if (distance < 1.0E-6) Vec3.ZERO else movement.scale((distance - (ticksUntilStrike - 1) * stepDistance.value) / distance)
        }
        val box = targetBox ?: return false
        val direction = box.center.subtract(destination.add(0.0, player.eyeHeight.toDouble(), 0.0)).normalize()
        val damage = DamageUtils.getSpearDamage(player, targetEntity, player.useItem, movement, direction, player.ticksUsingItem + ticksUntilStrike)
        val health = targetEntity.health + targetEntity.absorptionAmount
        return health.isFinite() && health > 0 && damage >= health
    }

    private fun updateTeleportDestination(spear: ItemStack) {
        val destination = straightTeleportPosition(spear)
        if (destination == null) {
            if (TeleportPath.active(this)) TeleportPath.cancel(this)
            pendingTeleport = null
            return
        }
        pendingTeleport = destination
        if (!TeleportPath.active(this)) {
            if (teleport(destination)) {
                pendingTeleport = null
            }
        } else {
            TeleportPath.retarget(this, destination)
            pendingTeleport = null
        }
    }

    private fun teleport(position: Vec3): Boolean {
        if (phase != Phase.Return && onlyInstKill.value && !canInstKill(position)) return false
        val player = mc.player ?: return false
        val destEye = position.add(0.0, player.eyeHeight.toDouble(), 0.0)
        val strikeRot = calculateAim(destEye)
        lockedYaw = strikeRot.yaw
        lockedPitch = strikeRot.pitch
        TeleportPath.aim(this, lockedYaw, lockedPitch)
        if (teleportType == "Simple") {
            if (startPos == null && phase == Phase.Approach) startPos = player.position()
            player.setPos(position.x, position.y, position.z)
            lockAim()
            arrived()
            return true
        }
        val type = when (teleportType) {
            "Step" -> TeleportPath.Type.Step
            "Vault" -> TeleportPath.Type.Vault
            "Wind" -> TeleportPath.Type.Wind
            else -> TeleportPath.Type.Bypass
        }
        val origin = player.position()
        val started = TeleportPath.start(
            this,
            position,
            type,
            bypassPackets.value.toInt(),
            if (teleportType == "Step") stepDistance.value else 0.0,
            teleportType == "Bypass" && bypassOnGround.value,
            lockedYaw,
            lockedPitch
        ) {
            arrived()
        }
        if (started && phase != Phase.Return && startPos == null) {
            startPos = origin
        }
        return started
    }

    private fun updatePrediction() {
        val targetEntity = target ?: return
        predictionOffset = if (prediction.value) {
            targetEntity.position().subtract(targetEntity.oldPosition()).scale(predictionTicks.value)
        } else {
            Vec3.ZERO
        }
        targetBox = targetEntity.boundingBox.move(predictionOffset)
    }

    private fun calculateAim(fromEye: Vec3): Rotation {
        val player = mc.player ?: return Rotation(0f, 0f)
        val box = targetBox ?: return Rotation(player.yRot, player.xRot)
        val aim = box.center
        val deltaX = aim.x - fromEye.x
        val deltaY = aim.y - fromEye.y
        val deltaZ = aim.z - fromEye.z
        val horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ)

        val targetYaw = Math.toDegrees(Math.atan2(-deltaX, deltaZ)).toFloat()
        val targetPitch = Math.toDegrees(-Math.atan2(deltaY, horizontalDistance)).toFloat()

        val baseYaw = if (silent.value) RotationManager.getServerRotation().yaw else player.yRot
        val basePitch = if (silent.value) RotationManager.getServerRotation().pitch else player.xRot

        return GCDUtil.applyGCD(Rotation(targetYaw, targetPitch), Rotation(baseYaw, basePitch))
    }

    private fun updateAim() {
        val player = mc.player ?: return
        val rot = calculateAim(player.eyePosition)
        lockedYaw = rot.yaw
        lockedPitch = rot.pitch
    }

    private fun lockAim() {
        updateAim()
        TeleportPath.aim(this, lockedYaw, lockedPitch)
        if (silent.value) {
            RotationManager.setRotation(Rotation(lockedYaw, lockedPitch), clientLook = false)
        } else {
            val player = mc.player ?: return
            player.yRot = lockedYaw
            player.xRot = lockedPitch
            player.yHeadRot = lockedYaw
            player.yBodyRot = lockedYaw
        }
    }

    private fun reset() {
        TeleportPath.cancel(this)
        val player = mc.player
        if (motion != null && player != null) {
            player.deltaMovement = Vec3.ZERO
        }
        target = null
        targetBox = null
        predictionOffset = Vec3.ZERO
        usedHand = null
        lastUseTicks = 0
        startPos = null
        phase = Phase.Approach
        arrivalTick = 0
        motion = null
        pendingTeleport = null
    }
}
