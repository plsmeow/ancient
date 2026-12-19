package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.client.util.inventory.SilentSwapUtil
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PacketSentEvent
import meow.ancient.event.events.PlayerPreMovementEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.HitAuraModule.ClickMode
import meow.ancient.module.modules.combat.HitAuraModule.SprintResetMode
import meow.ancient.module.modules.combat.hitaura.ClickerProcessor
import meow.ancient.module.modules.combat.hitaura.CriticalProcessor
import meow.ancient.module.modules.combat.hitaura.ShieldBreakProcessor
import meow.ancient.module.modules.combat.hitaura.SprintResetProcessor
import meow.ancient.module.modules.combat.hitaura.TargetSelector
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.protocol.game.ServerboundAttackPacket
import net.minecraft.network.protocol.game.ServerboundPunchPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import sweetie.evaware.flora.api.Commando

object TriggerBotModule : Module(
    name = "Trigger Bot",
    category = COMBAT
) {
    val targets = targets("Targets", setOf("minecraft:player"))
    val friendProtection by boolean("Friend Protection", true)
    val attackRange by number("Attack Range", 3.0, 1.0, 6.0, 0.05, 2, unit = "m")
    val throughWalls by boolean("Through Walls", false)
    val breakShield by boolean("Break Shield", true)
    val clickMode by enum("Click Mode", ClickMode.MODE_1_9, nameMapper = { it.displayName })
    val cps by number("CPS", 12.0, 1.0, 20.0, 0.5, 1, isVisible = { clickMode == ClickMode.MODE_1_8 })
    val cpsRandomization by boolean("Randomization", true, isVisible = { clickMode == ClickMode.MODE_1_8 })
    val cpsSpread by number(
        "Spread", 2.0, 0.5, 5.0, 0.5, 1,
        isVisible = { clickMode == ClickMode.MODE_1_8 && cpsRandomization }
    )
    val onlyCrits by boolean("Only Crits", true)
    val smartCrits by boolean("Smart Crits", true,
        isVisible = { onlyCrits })

    private val targetSelector = TargetSelector()
    private val clickerProcessor = ClickerProcessor()
    private val criticalProcessor = CriticalProcessor()
    private val sprintResetProcessor = SprintResetProcessor()
    private var pendingPlayer: LocalPlayer? = null
    private var pendingLevel: ClientLevel? = null
    private var pendingTick = -1
    private var sendingTargetId: Int? = null
    private var attackAccepted = false

    var target: LivingEntity? = null
        private set

    private fun clearPendingAttack() {
        pendingPlayer = null
        pendingLevel = null
        pendingTick = -1
    }

    private fun reset() {
        clearPendingAttack()
        target = null
        targetSelector.reset()
        clickerProcessor.reset()
        criticalProcessor.reset()
        sprintResetProcessor.reset()
    }

    override fun onEnable() = reset()

    override fun onDisable() = reset()

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) = reset()

    fun shouldPreventSprint(): Boolean =
        isEnabled() && !HitAuraModule.isEnabled() && sprintResetProcessor.isResettingSprint()

    private fun canUseContext(player: LocalPlayer, level: ClientLevel): Boolean =
        isEnabled() && !HitAuraModule.isEnabled() && mc.player === player && mc.level === level
            && !player.isDeadOrDying && !player.isSpectator && player.connection.connection.isConnected
            && player.connection.hasClientLoaded() && mc.gameMode != null && AnticheatManager.canUseContext(player)

    private fun selectTarget(player: LocalPlayer, level: ClientLevel): LivingEntity? {
        val start = player.eyePosition
        val end = start.add(player.lookAngle.scale(attackRange))
        val blockHit = if (throughWalls) null else level.clip(
            ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)
        )
        val blockDistanceSquared = if (blockHit != null && blockHit.type != HitResult.Type.MISS) {
            start.distanceToSqr(blockHit.location)
        } else Double.POSITIVE_INFINITY
        var nearest: Entity? = null
        var nearestDistanceSquared = attackRange * attackRange
        for (entity in level.entitiesForRendering()) {
            if (entity === player || entity.isRemoved || entity.isSpectator || !entity.isPickable) continue
            if (player.isPassenger && entity.rootVehicle === player.rootVehicle) continue
            val box = entity.boundingBox
            val distanceSquared = if (box.contains(start)) {
                0.0
            } else {
                val intersection = box.clip(start, end)
                if (intersection.isEmpty) continue
                start.distanceToSqr(intersection.get())
            }
            if (distanceSquared >= blockDistanceSquared || distanceSquared > nearestDistanceSquared) continue
            if (nearest != null && distanceSquared == nearestDistanceSquared && entity.id > nearest.id) continue
            nearest = entity
            nearestDistanceSquared = distanceSquared
        }
        val selected = nearest as? LivingEntity ?: return null
        if (selected is Player && selected.isCreative) return null
        if (!targetSelector.isValidTarget(selected, attackRange, 180.0f, targets, true, friendProtection)) return null
        return selected
    }

    private fun axeSlot(target: LivingEntity): Int {
        val player = mc.player ?: return -1
        if (!(breakShield || AutoMaceModule.wantsShieldBreak(target))
            || !ShieldBreakProcessor.isTargetBlocking(target, player.position())) return -1
        return ShieldBreakProcessor.findAxeInHotbar()
    }

    private fun isReadyForAttack(target: LivingEntity, ticksAhead: Int = 0): Boolean {
        when (AutoMaceModule.shieldStep(target)) {
            AutoMaceModule.ShieldStep.WAITING -> return false
            AutoMaceModule.ShieldStep.SMASH -> return true
            AutoMaceModule.ShieldStep.NONE -> Unit
        }
        if (axeSlot(target) >= 0) return clickerProcessor.isReadyToBreakShield(ticksAhead)
        val smash = AutoMaceModule.isSmashReady()
        if (!smash && BreachSwapModule.isActive() && !BreachSwapModule.isVirtualCooldownReady(ticksAhead)) return false
        if (!AutoMaceModule.isForceReady(target, ticksAhead)
            && !clickerProcessor.isReadyToClick(clickMode, cps, cpsRandomization, cpsSpread, ticksAhead > 0)) return false
        return if (ticksAhead > 0) criticalProcessor.shouldPrepareAttack(onlyCrits, smartCrits, smash)
            else criticalProcessor.isReadyForAttack(onlyCrits, smartCrits, SprintResetMode.fromName(AnticheatManager.sprintReset), smash)
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        clearPendingAttack()
        target = null
        val sprintMode = SprintResetMode.fromName(AnticheatManager.sprintReset)
        sprintResetProcessor.onUpdate()
        val player = mc.player ?: return
        val level = mc.level ?: return
        if (!canUseContext(player, level)) {
            sprintResetProcessor.reset()
            return
        }
        val selected = selectTarget(player, level)
        if (selected == null) {
            sprintResetProcessor.reset()
            return
        }
        target = selected
        sprintResetProcessor.prepareAttack(
            sprintMode,
            sprintMode != SprintResetMode.OFF && sprintMode != SprintResetMode.PACKET && axeSlot(selected) < 0
                && isReadyForAttack(selected, 1)
                && criticalProcessor.shouldPrepareSprintReset(onlyCrits, smartCrits, AutoMaceModule.isSmashReady())
        )
        pendingPlayer = player
        pendingLevel = level
        pendingTick = player.tickCount
    }

    @Commando
    fun onPreMovement(event: PlayerPreMovementEvent) {
        val expectedPlayer = pendingPlayer
        val expectedLevel = pendingLevel
        val expectedTarget = target
        val expectedTick = pendingTick
        clearPendingAttack()
        try {
            if (expectedPlayer == null || expectedLevel == null) return
            if (!canUseContext(expectedPlayer, expectedLevel)
                || expectedPlayer.tickCount != expectedTick && expectedPlayer.tickCount != expectedTick + 1) {
                target = null
                return
            }
            val selected = selectTarget(expectedPlayer, expectedLevel)
            target = selected
            if (selected == null || selected !== expectedTarget || expectedLevel.getEntity(selected.id) !== selected) return
            if (!isReadyForAttack(selected)) return
            attack(expectedPlayer, expectedLevel, selected)
        } finally {
            if (HitAuraModule.isEnabled()) sprintResetProcessor.reset()
            else sprintResetProcessor.onPreMovement()
        }
    }


    @Commando
    fun onPacketSent(event: PacketSentEvent) {
        val packet = event.packet as? ServerboundAttackPacket ?: return
        if (mc.isSameThread && packet.entityId() == sendingTargetId) attackAccepted = true
    }

    private fun attack(player: LocalPlayer, level: ClientLevel, target: LivingEntity) {
        if (!ActionCoordinator.canAct(this)) return
        val gameMode = mc.gameMode ?: return
        val mode = clickMode
        val attackCps = cps
        val randomize = cpsRandomization
        val spread = cpsSpread
        val sprintMode = SprintResetMode.fromName(AnticheatManager.sprintReset)
        val axe = axeSlot(target)
        val useAxe = axe >= 0
        val followUp = AutoMaceModule.shieldStep(target) == AutoMaceModule.ShieldStep.SMASH
        val forceMaceReady = !useAxe && (followUp || AutoMaceModule.isForceReady(target))
        var previousAxeSlot = -1
        var previousBreachSlot = -1
        var executed = false
        try {
            val preparation = if (useAxe) AutoMaceModule.AttackPreparation.NONE else AutoMaceModule.beforeAttack()
            if (preparation == AutoMaceModule.AttackPreparation.WAITING
                || forceMaceReady && preparation != AutoMaceModule.AttackPreparation.READY) return
            if (useAxe) {
                previousAxeSlot = ShieldBreakProcessor.swapToAxe(axe)
                if (SilentSwapUtil.serverSlot != axe) return
            } else if (preparation != AutoMaceModule.AttackPreparation.READY && BreachSwapModule.isActive()) {
                previousBreachSlot = BreachSwapModule.swapToBreachMace()
            }
            if (!canUseContext(player, level) || mc.gameMode !== gameMode
                || level.getEntity(target.id) !== target || selectTarget(player, level) !== target) return
            if (!useAxe) {
                val smash = preparation == AutoMaceModule.AttackPreparation.READY
                if (!criticalProcessor.isReadyForAttack(onlyCrits, smartCrits, sprintMode, smash)) return
                if (MaceKillModule.isEnabled()) MaceKillModule.doCrit()
                if (!sprintResetProcessor.preAttack(sprintMode)
                    || !criticalProcessor.isReadyForAttack(onlyCrits, smartCrits, SprintResetMode.OFF, smash)) return
            }
            if (!canUseContext(player, level) || mc.gameMode !== gameMode || level.getEntity(target.id) !== target) return
            executed = SilentSwapUtil.withServerSelection {
                if (useAxe && SilentSwapUtil.serverSlot != axe
                    || followUp && AutoMaceModule.shieldStep(target) != AutoMaceModule.ShieldStep.SMASH) return@withServerSelection false
                val animation = player.mainHandItem.attackAnimation
                if (mode == ClickMode.MODE_1_8) player.swing(InteractionHand.MAIN_HAND, animation, false)
                sendingTargetId = target.id
                attackAccepted = false
                try {
                    gameMode.attack(player, target)
                } finally {
                    sendingTargetId = null
                }
                if (!attackAccepted) return@withServerSelection false
                player.connection.send(ServerboundPunchPacket.INSTANCE)
                if (useAxe) AutoMaceModule.shieldAxeSent(target) else AutoMaceModule.finishShieldCombo()
                if (mode != ClickMode.MODE_1_8) player.swing(InteractionHand.MAIN_HAND, animation, false)
                true
            }
        } finally {
            try {
                if (executed) {
                    clickerProcessor.onAttackExecuted(mode, attackCps, randomize, spread)
                    BreachSwapModule.onAttackExecuted()
                }
            } finally {
                try {
                    if (mc.player === player && previousBreachSlot != -1) {
                        if (player.connection.connection.isConnected) {
                            BreachSwapModule.swapBack(previousBreachSlot)
                        } else {
                            player.inventory.selectedSlot = previousBreachSlot
                        }
                    }
                } finally {
                    try {
                        if (mc.player === player && previousAxeSlot != -1) ShieldBreakProcessor.swapBack(previousAxeSlot)
                    } finally {
                        try {
                            AutoMaceModule.afterAttack(executed)
                        } finally {
                            sprintResetProcessor.postAttack(executed && !useAxe)
                        }
                    }
                }
            }
        }
    }
}
