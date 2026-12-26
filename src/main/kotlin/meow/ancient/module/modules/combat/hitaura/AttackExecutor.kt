package meow.ancient.module.modules.combat.hitaura

import meow.ancient.client.extensions.inGame
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.client.util.inventory.SilentSwapUtil
import meow.ancient.client.util.rotation.RayTraceUtil
import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.client.util.rotation.Rotation
import meow.ancient.client.util.rotation.GCDUtil
import meow.ancient.network.SilentPacketQueue
import meow.ancient.module.modules.combat.AutoMaceModule
import meow.ancient.module.modules.combat.BreachSwapModule
import meow.ancient.module.modules.combat.CriticalsModule
import meow.ancient.module.modules.combat.HitAuraModule
import meow.ancient.module.modules.combat.MaceTargetModule
import meow.ancient.module.modules.combat.TpAuraModule
import meow.ancient.module.modules.combat.hitaura.rotation.impl.NeuroRotation
import meow.ancient.module.modules.combat.hitaura.rotation.impl.Grim1204Rotation
import meow.ancient.module.modules.combat.hitaura.rotation.impl.SlothTestRotation
import meow.ancient.module.modules.combat.HitAuraModule.ClickMode
import meow.ancient.module.modules.combat.HitAuraModule.SprintResetMode
import meow.ancient.module.modules.movement.AirStuckModule
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ServerboundAttackPacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundPunchPacket
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3

/** Execute before movement, using the last accepted server pose and accepted attack clocks. */
class AttackExecutor(
    private val clickerProcessor: ClickerProcessor,
    private val criticalProcessor: CriticalProcessor,
    private val sprintResetProcessor: SprintResetProcessor,
    private val rotationProcessor: AuraRotationProcessor
) {
    enum class WaitReason { IDLE, CONTEXT, PRIORITY, RANGE, WALL, COOLDOWN, CRIT, ROTATION, SLOT, READY, ATTACK }
    var waitReason = WaitReason.IDLE
        private set
    private var macePreparation: AutoMaceModule.AttackPreparation? = null
    private var sending: Packet<*>? = null
    private var accepted = false
    private var sentRotation: Rotation? = null
    private var sentPosition: Vec3? = null

    private fun wait(reason: WaitReason): Boolean { waitReason = reason; return false }

    fun onPacketSent(packet: Packet<*>) {
        if (packet === sending) accepted = true
        if (packet is ServerboundMovePlayerPacket) {
            val player = mc.player ?: return
            val rotation = sentRotation ?: Rotation(player.yRot, player.xRot)
            sentRotation = Rotation(packet.getYRot(rotation.yaw), packet.getXRot(rotation.pitch))
            val position = sentPosition ?: player.position()
            sentPosition = Vec3(packet.getX(position.x), packet.getY(position.y), packet.getZ(position.z))
        }
    }

    fun reset() {
        cancelPreparation()
        sentRotation = null
        sentPosition = null
        waitReason = WaitReason.IDLE
    }

    private fun lookingAt(target: LivingEntity, range: Double, walls: Boolean, rotation: Rotation? = null): Boolean {
        val player = mc.player ?: return false
        val eyes = sentPosition?.add(0.0, player.eyeHeight.toDouble(), 0.0) ?: player.eyePosition
        val direction = rotation ?: sentRotation ?: Rotation(player.yRot, player.xRot)
        return RayTraceUtil.isLookingAtEntity(target, direction, range, walls, eyes)
    }

    private fun grimAttackRotation(target: LivingEntity): Rotation? {
        val grim = rotationProcessor.getStrategy(HitAuraModule.rotationMode) as? Grim1204Rotation ?: return null
        val rotation = grim.getAttackRotation(target) ?: return null
        val player = mc.player ?: return null
        val previous = sentRotation ?: Rotation(player.yRot, player.xRot)
        return if (HitAuraModule.gcdFix) GCDUtil.applyGCD(rotation, previous) else rotation.normalizeTo(previous)
    }

    private fun sendAccepted(player: LocalPlayer, packet: Packet<*>): Boolean {
        accepted = false
        sending = packet
        return try {
            player.connection.send(packet)
            accepted
        } finally {
            sending = null
        }
    }

    private fun serverRange(target: LivingEntity, range: Double): Boolean {
        val player = mc.player ?: return false
        val eyes = sentPosition?.add(0.0, player.eyeHeight.toDouble(), 0.0) ?: player.eyePosition
        return RotationUtil.getDistanceToBox(target, eyes) <= range
    }

    fun geometryReady(target: LivingEntity, range: Double, rayTrace: Boolean, throughWalls: Boolean): Boolean {
        if (TpAuraModule.getRenderPosition(target) != null) return true
        if (!serverRange(target, range)) return wait(WaitReason.RANGE)
        val mode = HitAuraModule.rotationMode
        val strategy = rotationProcessor.getStrategy(mode)
        if (strategy is NeuroRotation && !strategy.isAttackReady()) return wait(WaitReason.ROTATION)
        val grimRotation = if (strategy is Grim1204Rotation && !AirStuckModule.disablesRayTrace)
            grimAttackRotation(target) ?: return wait(WaitReason.ROTATION) else null
        if (rayTrace && !lookingAt(target, range, throughWalls && !HitAuraModule.wallCheck, grimRotation))
            return wait(WaitReason.ROTATION)
        return true
    }

    fun cancelPreparation(releaseWeapon: Boolean = true) {
        if (macePreparation != null) {
            macePreparation = null
            AutoMaceModule.afterAttack(false)
        }
        if (releaseWeapon) SilentSwapUtil.releasePreparedSlot(HitAuraModule)
    }

    fun isBreakingShield(target: LivingEntity): Boolean {
        val player = mc.player ?: return false
        return (AutoMaceModule.wantsShieldBreak(target) || HitAuraModule.breakShield && !MaceTargetModule.isDivingAt(target))
            && ShieldBreakProcessor.isTargetBlocking(target, player.position()) && ShieldBreakProcessor.findAxeInHotbar() >= 0
    }

    private fun weaponSlot(target: LivingEntity): Int {
        if (isBreakingShield(target)) return ShieldBreakProcessor.findAxeInHotbar()
        val mace = AutoMaceModule.readyMaceSlot()
        if (mace >= 0) return mace
        if (BreachSwapModule.isActive()) return BreachSwapModule.findBreachMaceSlot()
        return mc.player?.inventory?.selectedSlot ?: -1
    }

    private fun smashReady(target: LivingEntity): Boolean {
        if (isBreakingShield(target)) return false
        if (AutoMaceModule.isSmashReady()) return true
        val player = mc.player ?: return false
        if (player.onGround() || player.isFallFlying || player.fallDistance <= 1.5) return false
        return player.inventory.getItem(weaponSlot(target)).`is`(Items.MACE)
    }

    private fun canReach(target: LivingEntity, range: Double): Boolean {
        if (!inGame || !AnticheatManager.canUseContext()) return wait(WaitReason.CONTEXT)
        if (!ActionCoordinator.canAct(HitAuraModule)) return wait(WaitReason.PRIORITY)
        if (TpAuraModule.isPendingVaultReturn()) return wait(WaitReason.CONTEXT)
        if (TpAuraModule.getRenderPosition(target) != null) return true
        if (RotationUtil.getDistanceToBox(target) > range) return wait(WaitReason.RANGE)
        if ((HitAuraModule.wallCheck || !HitAuraModule.throughWalls)
            && RayTraceUtil.findVisiblePoint(target, range) == null) return wait(WaitReason.WALL)
        return true
    }

    private fun clickReady(target: LivingEntity, mode: ClickMode, cps: Double, randomize: Boolean,
                           spread: Double, ticksAhead: Int): Boolean {
        when (AutoMaceModule.shieldStep(target)) {
            AutoMaceModule.ShieldStep.WAITING -> return wait(WaitReason.COOLDOWN)
            AutoMaceModule.ShieldStep.SMASH -> return true
            AutoMaceModule.ShieldStep.NONE -> Unit
        }
        if (isBreakingShield(target)) return clickerProcessor.isReadyToBreakShield(ticksAhead) || wait(WaitReason.COOLDOWN)
        val forceMace = AutoMaceModule.isForceReady(target, ticksAhead)
        if (forceMace) return true
        if (BreachSwapModule.isActive() && !AutoMaceModule.isSmashReady()
            && !BreachSwapModule.isVirtualCooldownReady(ticksAhead)) return wait(WaitReason.COOLDOWN)
        val player = mc.player ?: return false
        val slot = weaponSlot(target)
        if (slot !in 0..8) return wait(WaitReason.SLOT)
        return clickerProcessor.isReadyToClick(mode, cps, randomize, spread, ticksAhead > 0,
            player.inventory.getItem(slot), ticksAhead) || wait(WaitReason.COOLDOWN)
    }

    fun shouldPrepareAttack(target: LivingEntity, attackRange: Double, clickMode: ClickMode,
        cps: Double, randomizeCps: Boolean, cpsSpread: Double, onlyCrits: Boolean, smartCrits: Boolean,
        ticksAhead: Int = 0, sprintResetMode: SprintResetMode = SprintResetMode.OFF): Boolean {
        if (!canReach(target, attackRange)
            || !clickReady(target, clickMode, cps, randomizeCps, cpsSpread, ticksAhead)) return false
        if (!isBreakingShield(target)) {
            val smash = smashReady(target)
            val critical = if (ticksAhead > 0) criticalProcessor.shouldPrepareAttack(onlyCrits, smartCrits, smash, target)
                else criticalProcessor.isReadyForAttack(onlyCrits, smartCrits, sprintResetMode, smash, target)
            if (!critical) return wait(WaitReason.CRIT)
        }
        waitReason = WaitReason.READY
        return true
    }

    fun willClickNextTick(target: LivingEntity, attackRange: Double, clickMode: ClickMode,
        cps: Double, randomizeCps: Boolean, cpsSpread: Double): Boolean = canReach(target, attackRange)
        && clickReady(target, clickMode, cps, randomizeCps, cpsSpread, 1)

    fun ticksToAttack(target: LivingEntity, range: Double, mode: ClickMode, cps: Double,
        randomize: Boolean, spread: Double, horizon: Int): Int {
        if (!canReach(target, range)) return Int.MAX_VALUE
        for (ticks in 0..horizon) {
            if (clickReady(target, mode, cps, randomize, spread, ticks)) return ticks
        }
        return Int.MAX_VALUE
    }

    /** Every helper uses this same slot decision, including axe priority over a mace. */
    fun prepareWeapon(target: LivingEntity): Boolean {
        if (AutoMaceModule.shieldStep(target) == AutoMaceModule.ShieldStep.WAITING) return wait(WaitReason.COOLDOWN)
        val slot = weaponSlot(target)
        if (slot !in 0..8) return wait(WaitReason.SLOT)
        if (!SilentSwapUtil.prepareSlot(slot, 2, HitAuraModule)) return wait(WaitReason.SLOT)
        return true
    }

    fun prepareAttack(target: LivingEntity, range: Double): Boolean {
        val strategy = rotationProcessor.getStrategy(HitAuraModule.rotationMode)
        if (strategy is SlothTestRotation && !strategy.isReadyToAttack(target)) return wait(WaitReason.ROTATION)
        if (!canReach(target, range) || !prepareWeapon(target)) return false
        macePreparation = if (isBreakingShield(target)) AutoMaceModule.AttackPreparation.NONE else AutoMaceModule.beforeAttack()
        return macePreparation != AutoMaceModule.AttackPreparation.WAITING || wait(WaitReason.SLOT)
    }

    fun tryAttack(target: LivingEntity, attackRange: Double, clickMode: ClickMode, cps: Double,
        randomizeCps: Boolean, cpsSpread: Double, onlyCrits: Boolean, smartCrits: Boolean,
        sprintResetMode: SprintResetMode, rayTrace: Boolean, throughWalls: Boolean): Boolean {
        if (!shouldPrepareAttack(target, attackRange, clickMode, cps, randomizeCps, cpsSpread,
                onlyCrits, smartCrits, 0, sprintResetMode)) return false
        val teleport = TpAuraModule.getRenderPosition(target) != null
        val rotationMode = HitAuraModule.rotationMode
        val neuro = rotationProcessor.getStrategy(rotationMode) as? NeuroRotation
        val grim = rotationProcessor.getStrategy(rotationMode) as? Grim1204Rotation
        val walls = throughWalls && !HitAuraModule.wallCheck
        if (!geometryReady(target, attackRange, rayTrace, throughWalls)) return false
        val breakingShield = isBreakingShield(target)
        val shieldSmash = AutoMaceModule.shieldStep(target) == AutoMaceModule.ShieldStep.SMASH

        val player = mc.player ?: return false
        val level = mc.level ?: return false
        val gameMode = mc.gameMode ?: return false
        var moved = false
        var previousBreachSlot = -1
        var executed = false
        var restoreRotation: Rotation? = null
        try {
            val preparation = macePreparation ?: if (breakingShield) AutoMaceModule.AttackPreparation.NONE else AutoMaceModule.beforeAttack()
            if (preparation == AutoMaceModule.AttackPreparation.WAITING) return wait(WaitReason.SLOT)
            val slot = weaponSlot(target)
            if (SilentSwapUtil.serverSlot != slot) return wait(WaitReason.SLOT)
            val flightSmash = !breakingShield && MaceTargetModule.isDivingAt(target)
            if (shieldSmash && preparation != AutoMaceModule.AttackPreparation.READY) return wait(WaitReason.SLOT)
            if (flightSmash && (preparation != AutoMaceModule.AttackPreparation.READY ||
                    !player.inventory.getItem(slot).`is`(Items.MACE))) return wait(WaitReason.SLOT)
            if (!breakingShield && preparation != AutoMaceModule.AttackPreparation.READY && BreachSwapModule.isActive())
                previousBreachSlot = BreachSwapModule.swapToBreachMace()

            moved = TpAuraModule.beforeAttack(target)
            if (teleport && !moved) return wait(WaitReason.CONTEXT)
            if (!canReach(target, attackRange)) return false
            if (mc.player !== player || mc.level !== level || level.getEntity(target.id) !== target || !target.isAlive)
                return wait(WaitReason.CONTEXT)
            if (!breakingShield) {
                if (!sprintResetProcessor.preAttack(sprintResetMode)) return wait(WaitReason.CRIT)
                CriticalsModule.prepareAttack(target)
                if (!criticalProcessor.isReadyForAttack(
                        onlyCrits, smartCrits, SprintResetMode.OFF, smashReady(target), target
                    )) return wait(WaitReason.CRIT)
            }
            if (!serverRange(target, attackRange)) return wait(WaitReason.RANGE)
            if (grim != null && !AirStuckModule.disablesRayTrace) {
                val rotation = grimAttackRotation(target) ?: return wait(WaitReason.ROTATION)
                if (rayTrace && !lookingAt(target, attackRange, walls, rotation)) return wait(WaitReason.ROTATION)
                val previous = sentRotation?.copy() ?: Rotation(player.yRot, player.xRot)
                if (rotation != previous) {
                    restoreRotation = previous
                    if (!sendAccepted(player, ServerboundMovePlayerPacket.Rot(
                            rotation.yaw, rotation.pitch, player.onGround(), player.horizontalCollision)))
                        return wait(WaitReason.PRIORITY)
                }
            }
            // The actual accepted angle, rather than the prepared aim, authorizes the attack.
            if (rayTrace && !lookingAt(target, attackRange, walls)) return wait(WaitReason.ROTATION)
            executed = SilentSwapUtil.withServerSelection {
                if (SilentSwapUtil.serverSlot != slot) return@withServerSelection false
                if (flightSmash && (!AutoMaceModule.flightSmashReady(player) || !player.mainHandItem.`is`(Items.MACE)))
                    return@withServerSelection false
                if (shieldSmash && AutoMaceModule.shieldStep(target) != AutoMaceModule.ShieldStep.SMASH)
                    return@withServerSelection false
                gameMode.ensureHasSentCarriedItem()
                if (!sendAccepted(player, ServerboundAttackPacket(target.id))) return@withServerSelection false
                player.connection.send(ServerboundPunchPacket.INSTANCE)
                if (breakingShield) AutoMaceModule.shieldAxeSent(target) else AutoMaceModule.finishShieldCombo()
                player.attack(target)
                player.resetAttackStrengthTicker()
                player.swing(InteractionHand.MAIN_HAND, player.mainHandItem.attackAnimation, false)
                true
            }
            if (!executed) return wait(WaitReason.PRIORITY)
            neuro?.notifyAttack()
            waitReason = WaitReason.ATTACK
            return true
        } finally {
            CriticalsModule.finishAttack()
            try {
                val restore = restoreRotation
                if (restore != null && sentRotation != restore && mc.player === player && mc.level === level
                    && player.connection.connection.isConnected) {
                    // Restore even if a listener cancels the attack after accepting the spoofed angle.
                    SilentPacketQueue.send(player.connection.connection, ServerboundMovePlayerPacket.Rot(
                        restore.yaw, restore.pitch, player.onGround(), player.horizontalCollision))
                }
            } finally {
                try {
                    if (moved) TpAuraModule.afterAttack()
                    if (executed) {
                        clickerProcessor.onAttackExecuted(clickMode, cps, randomizeCps, cpsSpread)
                        BreachSwapModule.onAttackExecuted()
                    }
                } finally {
                    try {
                        if (previousBreachSlot >= 0) BreachSwapModule.swapBack(previousBreachSlot)
                    } finally {
                        try {
                            macePreparation = null
                            AutoMaceModule.afterAttack(executed)
                        } finally {
                            sprintResetProcessor.postAttack(executed && !breakingShield)
                            if (executed) SilentSwapUtil.releasePreparedSlot(HitAuraModule)
                        }
                    }
                }
            }
        }
    }
}
