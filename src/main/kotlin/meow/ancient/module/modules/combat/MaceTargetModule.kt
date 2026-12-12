package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.inventory.InventoryActionSource
import meow.ancient.client.util.inventory.InventoryUtil
import meow.ancient.client.util.rotation.MoveFixMode
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerMovementSentEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.mixin.FireworkRocketEntityAccessor
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.hitaura.TargetSelector
import meow.ancient.module.modules.movement.InventoryMoveModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.ClientInput
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.util.Mth
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Pose
import net.minecraft.world.entity.player.Input
import net.minecraft.world.entity.projectile.FireworkRocketEntity
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando
import kotlin.math.abs
import kotlin.math.ceil

object MaceTargetModule : Module(
    name = "MaceTarget",
    category = COMBAT,
    description = "Climbs and dives with an elytra for HitAura and AutoMace smash attacks"
) {
    private enum class Phase { Climb, Turn, Dive, Strike, Recover }

    private val range by number("Target Range", 40.0, 12.0, 72.0, 1.0, 0, unit = "b")
    private val height by number("Climb Height", 16.0, 8.0, 28.0, 1.0, 0, unit = "b")
    private val selector = TargetSelector()
    private val headings = floatArrayOf(0f, 30f, -30f, 60f, -60f, 90f, -90f, 135f, -135f, 180f)
    private val pitches = floatArrayOf(-45f, -38f, -52f)
    private var owner: LocalPlayer? = null
    private var target: LivingEntity? = null
    private var phase = Phase.Climb
    private var phaseTick = 0
    private var nextPlanTick = 0
    private var nextRocketTick = 0
    private var rocketQueued = false
    private var reopenRequired = false
    private var airborneTicks = 0
    private var generation = 0
    private var apex: Vec3? = null
    private var steering: Rotation? = null

    override fun onDisable() = reset()

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) = reset()

    fun controlledTarget(): LivingEntity? = target.takeIf { isEnabled() && owner === mc.player }

    fun isDiving(): Boolean = (phase == Phase.Dive || phase == Phase.Strike) && controlledTarget() != null

    fun isDivingAt(entity: LivingEntity): Boolean = isDiving() && controlledTarget() === entity

    fun flightRotation(player: LocalPlayer): Rotation? =
        steering.takeIf { isEnabled() && owner === player && player.isFallFlying }

    fun onSmash(entity: LivingEntity) {
        if (phase != Phase.Strike || !isDivingAt(entity)) return
        val player = owner ?: return
        recoverAfterStrike(player)
    }

    private fun recoverAfterStrike(player: LocalPlayer) {
        AutoMaceModule.finishFlightSmash(player)
        if (rocketQueued) {
            InventoryMoveModule.cancelInventoryActions(this)
            generation++
            rocketQueued = false
        }
        reopenRequired = true
        nextRocketTick = player.tickCount
        steering = null
        apex = null
        changePhase(Phase.Recover, player)
    }

    @Commando
    fun onMovementSent(event: PlayerMovementSentEvent) {
        val player = owner ?: return
        if (player === mc.player) {
            airborneTicks = if (player.onGround()) 0 else (airborneTicks + 1).coerceAtMost(2)
        }
    }

    fun onInputUpdate(input: ClientInput) {
        val player = owner ?: return
        if (!isEnabled() || player !== mc.player || player.input !== input || target == null || phase == Phase.Strike ||
            InventoryMoveModule.isInventoryActionSlowed() || !canControl(player) ||
            !LivingEntity.canGlideUsing(player.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST)) return
        val keys = input.keyPresses
        val jump = player.onGround() || !player.isFallFlying && airborneTicks >= 2 && !player.lastSentInput.jump()
        if (jump != keys.jump()) {
            input.keyPresses = Input(keys.forward(), keys.backward(), keys.left(), keys.right(),
                jump, keys.shift(), keys.sprint())
        }
    }

    @Commando(priority = 10)
    fun onUpdate(event: PlayerUpdateEvent) {
        val player = mc.player
        val level = mc.level
        if (player == null || level == null || !canControl(player)) {
            if (owner != null) reset()
            return
        }
        if (owner !== player) {
            reset()
            owner = player
        }
        if (phase == Phase.Strike) {
            val enemy = target
            if (player.onGround() || player.tickCount - phaseTick >= 4 || enemy == null || !validTarget(level, enemy)) {
                recoverAfterStrike(player)
            }
            return
        }
        val glider = player.getItemBySlot(EquipmentSlot.CHEST)
        if (!LivingEntity.canGlideUsing(glider, EquipmentSlot.CHEST)) {
            steering = null
            if (phase != Phase.Recover || player.tickCount - phaseTick > 20) reset()
            return
        }
        if (reopenRequired) {
            if (player.tickCount - phaseTick > 20) {
                reset()
                return
            }
            if (!isGliding(player)) return
            reopenRequired = false
        }

        val locked = target
        if (locked != null && !validTarget(level, locked)) {
            reset()
            owner = player
        }
        val enemy = target ?: run {
            if (player.tickCount < nextPlanTick) return
            nextPlanTick = player.tickCount + 5
            if (rocketSlot(player) < 0 || InventoryUtil.findBestChestplateSlot() < 0 ||
                (0..8).none { player.inventory.getItem(it).`is`(Items.MACE) }) return
            val selected = selector.updateTarget(range, HitAuraModule.fov.toFloat(), HitAuraModule.priority,
                HitAuraModule.TargetMode.SINGLE, HitAuraModule.targets, false, HitAuraModule.friendProtection) ?: return
            val plan = chooseApex(level, player, selected.boundingBox.center) ?: return
            apex = plan
            target = selected
            changePhase(Phase.Climb, player)
            selected
        }

        val origin = player.position()
        val center = enemy.boundingBox.center
        val lead = enemy.position().subtract(enemy.oldPosition()).multiply(1.0, 0.0, 1.0)
        val approach = center.add(lead.scale((origin.distanceTo(center) / 2.5).coerceIn(0.0, 4.0)))
        if (phase == Phase.Dive && (origin.y < center.y + 0.2 || player.horizontalCollision || player.onGround() ||
                player.tickCount - phaseTick > 40 || !clear(level, player, origin, approach))) {
            apex = null
            changePhase(Phase.Recover, player)
        }
        if (phase == Phase.Dive && canStageStrike(player, enemy, lead) && AutoMaceModule.stageFlightSmash(player)) {
            player.stopFallFlying()
            changePhase(Phase.Strike, player)
            return
        }
        if (phase == Phase.Climb || phase == Phase.Recover) {
            val goal = apex ?: chooseApex(level, player, center)?.also { apex = it }
            if (goal == null || player.tickCount - phaseTick > 60 ||
                !clear(level, player, origin, goal)) {
                reset()
                return
            }
            if (origin.y >= goal.y - 1.0 || origin.distanceToSqr(goal) < 6.25) {
                changePhase(Phase.Turn, player)
            } else {
                steer(player, RotationUtil.getRotationToVec(goal, origin).let {
                    Rotation(it.yaw, it.pitch.coerceIn(-62f, -28f))
                })
                if (isGliding(player)) boost(player)
                return
            }
        }

        if (!isGliding(player)) return
        val rotation = RotationUtil.getRotationToVec(approach, origin)
        val aligned = steer(player, rotation)
        if (phase == Phase.Turn && aligned) {
            if (!clear(level, player, origin, approach)) {
                apex = null
                changePhase(Phase.Recover, player)
                return
            }
            changePhase(Phase.Dive, player)
            boost(player)
        } else if (phase == Phase.Turn && player.tickCount - phaseTick > 12) {
            apex = null
            changePhase(Phase.Recover, player)
        } else if (phase == Phase.Dive && player.tickCount - phaseTick <= 8 && origin.distanceToSqr(center) > 64.0) {
            boost(player)
        }
    }

    private fun validTarget(level: ClientLevel, entity: LivingEntity): Boolean =
        level.getEntity(entity.id) === entity && selector.isValidTarget(entity, range + height, 360f,
            HitAuraModule.targets, true, HitAuraModule.friendProtection)

    private fun canControl(player: LocalPlayer): Boolean = HitAuraModule.isEnabled() && AutoMaceModule.isEnabled() &&
        player.isAlive && !player.isSpectator && player.connection.connection.isConnected &&
        player.connection.hasClientLoaded() && mc.gameMode != null && mc.cameraEntity === player &&
        !player.abilities.flying && !player.isPassenger && !player.isInWater && !player.isInLava &&
        !player.onClimbable() && !player.hasEffect(MobEffects.LEVITATION) && mc.gui.screen() == null

    private fun isGliding(player: LocalPlayer): Boolean =
        !player.onGround() && airborneTicks >= 2 && player.isFallFlying

    private fun canStageStrike(player: LocalPlayer, enemy: LivingEntity, lead: Vec3): Boolean {
        val velocity = player.deltaMovement
        if (!isGliding(player) || velocity.y >= 0.0) return false
        val reach = if (HitAuraModule.rotationMode == HitAuraModule.RotationMode.GRIM_1204)
            HitAuraModule.attackRange.coerceAtMost(3.0) else HitAuraModule.attackRange
        val eye = player.position().add(0.0, player.getEyeHeight(Pose.STANDING).toDouble(), 0.0)
        for (ticks in 1..2) {
            val nextEye = eye.add(velocity.scale(ticks.toDouble()))
            val nextBox = enemy.boundingBox.move(lead.scale(ticks.toDouble()))
            if (nextEye.distanceToSqr(RotationUtil.getNearestPoint(nextEye, nextBox)) <= reach * reach) return true
        }
        return false
    }

    private fun steer(player: LocalPlayer, goal: Rotation): Boolean {
        val previous = steering ?: Rotation(player.yRot, player.xRot)
        val yaw = Mth.wrapDegrees(goal.yaw - previous.yaw)
        val pitch = goal.pitch - previous.pitch
        val next = Rotation(previous.yaw + yaw.coerceIn(-45f, 45f), previous.pitch + pitch.coerceIn(-30f, 30f))
        steering = next
        RotationManager.setRotation(next, moveFix = MoveFixMode.SILENT, keepTicks = 0)
        return abs(yaw) <= 45f && abs(pitch) <= 30f
    }

    private fun chooseApex(level: ClientLevel, player: LocalPlayer, center: Vec3): Vec3? {
        val origin = player.position()
        val away = origin.subtract(center)
        val baseYaw = if (away.horizontalDistanceSqr() > 0.25)
            RotationUtil.getRotationToVec(origin.add(away), origin).yaw else player.yRot
        val rise = maxOf(5.0, center.y + height - origin.y)
        val heading = steering?.yaw ?: player.yRot
        var best: Vec3? = null
        var bestScore = Double.POSITIVE_INFINITY
        for (offset in headings) for (pitch in pitches) {
            val yaw = baseYaw + offset
            val look = Vec3.directionFromRotation(pitch, yaw)
            val end = origin.add(look.scale(rise / look.y))
            val score = abs(Mth.wrapDegrees(yaw - heading)) + abs(offset) * 0.5 + abs(pitch + 45f)
            if (score >= bestScore || !clear(level, player, origin, end) || !clear(level, player, end, center)) continue
            best = end
            bestScore = score
        }
        return best
    }

    private fun clear(level: ClientLevel, player: LocalPlayer, from: Vec3, to: Vec3): Boolean {
        val delta = to.subtract(from)
        val bounds = player.boundingBox.deflate(0.01)
        val origin = player.position()
        val steps = ceil(delta.length() / 1.5).toInt().coerceAtLeast(1)
        for (step in 1..steps) {
            val point = from.add(delta.scale(step.toDouble() / steps))
            val box = bounds.move(point.subtract(origin))
            if (box.minY < level.minY || box.maxY > level.maxY || !level.hasChunkAt(BlockPos.containing(point)) ||
                level.getBlockCollisions(player, box).iterator().hasNext()) return false
        }
        return true
    }

    private fun rocketSlot(player: LocalPlayer): Int =
        if (player.offhandItem.`is`(Items.FIREWORK_ROCKET)) player.inventory.selectedSlot
        else InventoryUtil.findItem(Items.FIREWORK_ROCKET)

    private fun boost(player: LocalPlayer) {
        if (rocketQueued || player.tickCount < nextRocketTick || !isGliding(player) ||
            player.isUsingItem || !ActionCoordinator.canAct(this)) return
        if (mc.level?.entitiesForRendering()?.any { it is FireworkRocketEntity && !it.isRemoved &&
                (it as FireworkRocketEntityAccessor).`ancient$getAttachedToEntity`() === player } == true) return
        val slot = rocketSlot(player)
        if (slot < 0) return
        val request = generation
        rocketQueued = true
        nextRocketTick = player.tickCount + 8
        InventoryMoveModule.runInventoryAction(InventoryActionSource.fromInventorySlot(slot), Runnable {
            if (request != generation) return@Runnable
            rocketQueued = false
            if (isEnabled() && owner === player && mc.player === player && canControl(player) &&
                phase != Phase.Strike && isGliding(player)) {
                InventoryUtil.swapAndUse(Items.FIREWORK_ROCKET)
            }
        }, this)
        if (slot in 0..8) rocketQueued = false
    }

    private fun changePhase(next: Phase, player: LocalPlayer) {
        phase = next
        phaseTick = player.tickCount
    }

    private fun reset() {
        if (phase == Phase.Strike) owner?.let(AutoMaceModule::finishFlightSmash)
        if (rocketQueued) InventoryMoveModule.cancelInventoryActions(this)
        generation++
        rocketQueued = false
        reopenRequired = false
        airborneTicks = 0
        owner = null
        target = null
        apex = null
        steering = null
        phase = Phase.Climb
        phaseTick = 0
        nextPlanTick = 0
        nextRocketTick = 0
        selector.reset()
    }
}
