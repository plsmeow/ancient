package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.mc
import meow.ancient.client.gui.material.ClickGuiScreen
import meow.ancient.client.gui.material.components.AdvancedSettingsWindow
import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.rotation.MoveFixMode
import meow.ancient.client.util.rotation.RotationManager
import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerPreMovementEvent
import meow.ancient.event.events.PacketSentEvent
import net.minecraft.client.player.LocalPlayer
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.hitaura.*
import meow.ancient.module.modules.combat.hitaura.rotation.AdvancedRotationSettings
import meow.ancient.module.modules.combat.hitaura.rotation.impl.AdvancedRotation
import meow.ancient.module.modules.movement.SpeedModule
import meow.ancient.module.setting.ActionSetting
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object HitAuraModule : Module(
    name = "HitAura",
    category = COMBAT,
    description = "Attacks before player physics using ThunderHack crit timing"
) {
    enum class TargetPriority(val displayName: String) {
        DISTANCE("Distance"),
        HEALTH("Health"),
        FOV("FOV"),
        HURT_TIME("HurtTime"),
        ARMOR("Armor");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): TargetPriority =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: DISTANCE
        }
    }

    enum class TargetMode(val displayName: String) {
        SINGLE("Single"),
        SWITCH("Switch");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): TargetMode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: SINGLE
        }
    }

    enum class RotationMode(val displayName: String) {
        VANILLA("Vanilla"),
        SNAP("Snap"),
        SPOOKY_TIME("SpookyTime"),
        TEST("Test"),
        TEST2("Test2"),
        SLOTH_070926("Sloth 07.09.26"),
        WELLMINE("Wellmine old"),
        NO_ROT("NoRot"),
        LONY_GRIEF("LonyGrief"),
        FUNTIME("Funtime"),
        UNIVERSAL("Universal"),
        GRIM_1204("Grim 1.20.4"),
        GRIM_FUN("GrimFun"),
        MLSAC("MlsAC"),
        NEURO("Neuro"),
        ADVANCED("Advanced");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): RotationMode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: VANILLA
        }
    }

    enum class AimPointMode(val displayName: String) {
        MULTIPOINT("Multipoint"),
        NEAREST("Nearest"),
        HEAD("Head"),
        CHEST("Chest");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): AimPointMode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: MULTIPOINT
        }
    }

    enum class ClickMode(val displayName: String) {
        MODE_1_9("1.9"),
        MODE_1_8("1.8");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): ClickMode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: MODE_1_9
        }
    }

    enum class SprintResetMode(val displayName: String) {
        LEGIT("Legit"),
        PACKET("Packet"),
        LB("LB"),
        OFF("Off");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): SprintResetMode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: PACKET
        }
    }

    // Target selection & Priority & FOV
    val targets = targets(
        name = "Targets",
        value = setOf("minecraft:player")
    )
    val friendProtection by boolean(
        name = "Friend Protection",
        value = true,
        description = ""
    )
    val targetMode by enum(
        name = "Target Mode",
        defaultValue = TargetMode.SINGLE,
        nameMapper = { it.displayName },
        description = ""
    )
    val priority by enum(
        name = "Priority",
        defaultValue = TargetPriority.DISTANCE,
        nameMapper = { it.displayName },
        description = ""
    )
    val fov by number(
        name = "FOV",
        value = 180.0,
        min = 15.0,
        max = 180.0,
        step = 1.0,
        precision = 0,
        unit = "°",
        description = ""
    )

    // Distances & RayTrace
    val attackRange by number(
        name = "Attack Range",
        value = 3.0,
        min = 1.0,
        max = 6.0,
        step = 0.05,
        precision = 2,
        unit = "m",
        description = ""
    )
    val aimRange by number(
        name = "Aim Range",
        value = 1.0,
        min = 0.0,
        max = 6.0,
        step = 0.05,
        precision = 2,
        unit = "m",
        description = "Additional distance beyond attack range to begin aiming"
    )
    val rayTrace by boolean(
        name = "RayTrace",
        value = true,
        description = ""
    )
    val wallCheck by boolean(
        name = "WallCheck",
        value = true,
        description = "Requires a clear view before attacking, including when RayTrace is disabled"
    )
    val throughWalls get() = !wallCheck

    val breakShield by boolean(
        name = "Break Shield",
        value = true,
        description = ""
    )

    val elytraTarget by boolean(
        name = "ElytraTarget",
        value = false,
        description = ""
    )
    val elytraDistance by number(
        name = "Elytra Dist",
        value = 100.0,
        min = 10.0,
        max = 300.0,
        step = 5.0,
        precision = 0,
        unit = "m",
        isVisible = { elytraTarget }
    )
    val elytraPredict by boolean(
        name = "Elytra Predict",
        value = true,
        isVisible = { elytraTarget }
    )
    val elytraPredictTicks by number(
        name = "Predict Ticks",
        value = 3.0,
        min = 1.0,
        max = 10.0,
        step = 0.5,
        precision = 1,
        isVisible = { elytraTarget && elytraPredict }
    )
    val elytraFreeze by boolean(
        name = "Freeze",
        value = false,
        isVisible = { elytraTarget }
    )

    // Rotations, GCD & MoveFix
    val rotationMode by enum(
        name = "Rotation",
        defaultValue = RotationMode.VANILLA,
        nameMapper = { it.displayName },
        description = ""
    )
    val neuroSpeed by number(
        name = "Neuro Speed",
        value = 1.0,
        min = 0.1,
        max = 2.0,
        step = 0.05,
        precision = 2,
        isVisible = { rotationMode == RotationMode.NEURO }
    )
    val neuroSnap by boolean(
        name = "Neuro Snap",
        value = false,
        isVisible = { rotationMode == RotationMode.NEURO }
    )
    val neuroSnapTicks by number(
        name = "Neuro Snap Ticks",
        value = 2.0,
        min = 1.0,
        max = 10.0,
        step = 1.0,
        precision = 0,
        isVisible = { rotationMode == RotationMode.NEURO && neuroSnap }
    )
    val aimPoint by enum(
        name = "Aim Point",
        defaultValue = AimPointMode.MULTIPOINT,
        nameMapper = { it.displayName },
        description = ""
    )
    val rotationSpeed by number(
        name = "Rot Speed",
        value = 75.0,
        min = 10.0,
        max = 180.0,
        step = 1.0,
        precision = 0,
        unit = "°",
        description = "",
        isVisible = { rotationMode != RotationMode.SNAP && rotationMode != RotationMode.GRIM_1204 && rotationMode != RotationMode.NEURO }
    )
    val gcdFix by boolean(
        name = "GCD Fix",
        value = true,
        description = ""
    )
    val moveFix by enum(
        name = "Move Fix",
        defaultValue = MoveFixMode.SILENT,
        nameMapper = { it.displayName },
        description = "",
        isVisible = { rotationMode != RotationMode.GRIM_1204 }
    )

    // Click Mode 1.8 / 1.9 & CPS & Randomization
    val clickMode by enum(
        name = "Click Mode",
        defaultValue = ClickMode.MODE_1_9,
        nameMapper = { it.displayName },
        description = ""
    )
    val cps by number(
        name = "CPS",
        value = 12.0,
        min = 1.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        description = "",
        isVisible = { clickMode == ClickMode.MODE_1_8 }
    )
    val cpsRandomization by boolean(
        name = "Randomization",
        value = true,
        description = "",
        isVisible = { clickMode == ClickMode.MODE_1_8 }
    )
    val cpsSpread by number(
        name = "Spread",
        value = 2.0,
        min = 0.5,
        max = 5.0,
        step = 0.5,
        precision = 1,
        description = "",
        isVisible = { clickMode == ClickMode.MODE_1_8 && cpsRandomization }
    )

    // Criticals & Sprint Reset
    val onlyCrits by boolean(
        name = "Only Crits",
        value = true,
        description = "Wait for airborne fall distance; allow ordinary attacks when crits are blocked"
    )
    val smartCrits by boolean(
        name = "Smart Crits",
        value = true,
        description = "Allow attacks without holding jump; disabling waits for a real fall when crits are possible",
        isVisible = { onlyCrits }
    )
    val advancedSettings = AdvancedRotationSettings(this)
    private val advancedSettingsButton = register(ActionSetting(
        "Настройка Advanced",
        action = { ClickGuiScreen.openEditor(AdvancedSettingsWindow(advancedSettings)) },
        description = "Configure Advanced rotation, curves and manual hitbox points",
        isVisible = { rotationMode == RotationMode.ADVANCED }
    ))


    // Modular processors
    val targetSelector = TargetSelector()
    val rotationProcessor = AuraRotationProcessor(advancedSettings)
    val criticalProcessor = CriticalProcessor(thunderHackTiming = true)
    val clickerProcessor = ClickerProcessor(thunderHackTiming = true)
    val sprintResetProcessor = SprintResetProcessor()
    val attackExecutor = AttackExecutor(
        clickerProcessor = clickerProcessor,
        criticalProcessor = criticalProcessor,
        sprintResetProcessor = sprintResetProcessor,
        rotationProcessor = rotationProcessor
    )

    var predictedAimPoint: Vec3? = null
        private set

    val currentTarget: LivingEntity?
        get() = MaceTargetModule.controlledTarget() ?: targetSelector.currentTarget

    fun shouldPreventSprint(): Boolean {
        if (!isEnabled()) return false
        return sprintResetProcessor.isResettingSprint()
    }

    private fun canUseContext(player: LocalPlayer): Boolean = !player.isDeadOrDying && !player.isSpectator
        && player.connection.connection.isConnected && player.connection.hasClientLoaded() && mc.gameMode != null
        && player.containerMenu.carried.isEmpty && AnticheatManager.canUseContext(player)

    @Commando
    fun onPacketSent(event: PacketSentEvent) {
        if (mc.isSameThread) {
            attackExecutor.onPacketSent(event.packet)
            clickerProcessor.onPacketSent(event.packet)
        }
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) {
        attackExecutor.cancelPreparation()
        targetSelector.reset()
        rotationProcessor.reset()
        clickerProcessor.reset()
        attackExecutor.reset()
        criticalProcessor.reset()
        sprintResetProcessor.reset()
        predictedAimPoint = null
        RotationManager.resetImmediate()
    }

    override fun onEnable() {
        attackExecutor.cancelPreparation()
        targetSelector.reset()
        rotationProcessor.reset()
        clickerProcessor.reset()
        attackExecutor.reset()
        criticalProcessor.reset()
        sprintResetProcessor.reset()
    }

    override fun onDisable() {
        attackExecutor.cancelPreparation()
        targetSelector.reset()
        rotationProcessor.reset()
        clickerProcessor.reset()
        attackExecutor.reset()
        criticalProcessor.reset()
        sprintResetProcessor.reset()
        predictedAimPoint = null
        RotationManager.resetImmediate()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        attackExecutor.cancelPreparation(releaseWeapon = false)
        predictedAimPoint = null
        sprintResetProcessor.onUpdate()
        if (!ActionCoordinator.canAct(this)) {
            attackExecutor.cancelPreparation()
            sprintResetProcessor.cancelPreparation()
            return
        }
        val sprintMode = SprintResetMode.fromName(AnticheatManager.sprintReset)
        sprintResetProcessor.prepareAttack(sprintMode, false)
        safeRun {
            if (!canUseContext(player)) {
                attackExecutor.cancelPreparation()
                targetSelector.reset()
                sprintResetProcessor.reset()
                rotationProcessor.reset()
                RotationManager.resetImmediate()
                return@safeRun
            }

            val rotMode = rotationMode
            val maxReach = if (rotMode == RotationMode.GRIM_1204) attackRange.coerceAtMost(3.0) else attackRange
            val flightTarget = MaceTargetModule.controlledTarget()
            val elytraTargetActive = elytraTarget && player.isFallFlying
            val effectiveAimRange = maxOf(
                if (elytraTargetActive) elytraDistance.coerceAtLeast(maxReach) else maxReach + aimRange,
                if (flightTarget != null) maxReach + 8.0 else 0.0,
                TpAuraModule.searchRange
            )
            val priorityMode = priority
            val tMode = targetMode

            val target = flightTarget ?: targetSelector.updateTarget(
                aimRange = maxOf(effectiveAimRange, SpeedModule.targetSearchRange()),
                fov = fov.toFloat(),
                priority = priorityMode,
                targetMode = tMode,
                allowedTargets = targets,
                throughWalls = throughWalls && !wallCheck,
                ignoreFriends = friendProtection,
                attackRange = maxReach
            )
            if (target == null || (RotationUtil.getDistanceToBox(target) > effectiveAimRange + HitBoxesModule.expandAmount(target)
                    && TpAuraModule.getRenderPosition(target) == null)) {
                attackExecutor.cancelPreparation()
                sprintResetProcessor.reset()
                if (rotMode == RotationMode.ADVANCED) {
                    (rotationProcessor.getStrategy(rotMode) as AdvancedRotation).onTargetLost()
                }
                if (rotMode == RotationMode.NEURO) rotationProcessor.returnNeuroRotation(moveFix, gcdFix)
                if (rotMode == RotationMode.GRIM_1204) rotationProcessor.getStrategy(rotMode).reset()
                return@safeRun
            }
            if (flightTarget != null && !MaceTargetModule.isDivingAt(flightTarget)) {
                attackExecutor.cancelPreparation()
                sprintResetProcessor.cancelPreparation()
                return@safeRun
            }
            val mayStrike = flightTarget == null || AutoMaceModule.flightSmashReady(player)

            val pointMode = aimPoint
            val moveFixMode = moveFix
            val cMode = clickMode

            // Hold the selected weapon while it charges; swapping it back every tick restarts server charge.
            val weaponPrepared = if (mayStrike && (RotationUtil.getDistanceToBox(target) <= maxReach
                || TpAuraModule.getRenderPosition(target) != null)) attackExecutor.prepareWeapon(target, 1)
            else {
                attackExecutor.cancelPreparation()
                false
            }

            val sprintLead = AttackTiming.SPRINT_PREPARATION_TICKS
            val sprintWindow = attackExecutor.shouldPrepareAttack(
                target = target,
                attackRange = maxReach,
                clickMode = cMode,
                cps = cps,
                randomizeCps = cpsRandomization,
                cpsSpread = cpsSpread,
                onlyCrits = onlyCrits,
                smartCrits = smartCrits,
                ticksAhead = sprintLead
            )
            val overrideAimPoint = if (elytraTargetActive && elytraPredict && target.isFallFlying) {
                val targetVel = target.deltaMovement
                target.position().add(
                    targetVel.x * elytraPredictTicks,
                    targetVel.y * elytraPredictTicks + target.eyeHeight * 0.75,
                    targetVel.z * elytraPredictTicks
                )
            } else null
            predictedAimPoint = overrideAimPoint

            if (flightTarget == null && elytraTargetActive && elytraFreeze) {
                val distToTarget = player.position().distanceTo(target.position())
                if (distToTarget < 5.0) {
                    player.deltaMovement = net.minecraft.world.phys.Vec3(0.0, player.deltaMovement.y.coerceAtLeast(-0.05), 0.0)
                }
            }

            rotationProcessor.processRotation(
                target = target,
                rotationMode = rotMode,
                aimPointMode = pointMode,
                rotationSpeed = rotationSpeed.toFloat(),
                gcdEnabled = gcdFix,
                moveFixMode = moveFixMode,
                shouldSnapNow = sprintWindow,
                overrideAimPoint = overrideAimPoint,
                visibilityRange = effectiveAimRange
            )
            if (!mayStrike) {
                sprintResetProcessor.cancelPreparation()
                return@safeRun
            }

            val enforceRayTrace = rayTrace && !player.isFallFlying && rotMode != RotationMode.NO_ROT
                && rotMode != RotationMode.GRIM_1204
            // Check the accepted pose; packet-only Grim checks its prepared ray before spoofing it.
            val geometryReady = attackExecutor.geometryReady(target, maxReach, enforceRayTrace, throughWalls)
            val prepareSprint = !attackExecutor.isBreakingShield(target) && weaponPrepared
                && criticalProcessor.shouldPrepareSprintReset(
                    onlyCrits, smartCrits, sprintWindow, AutoMaceModule.isSmashReady(sprintLead), geometryReady
                )
            if (prepareSprint) sprintResetProcessor.prepareAttack(sprintMode, true)
            else sprintResetProcessor.cancelPreparation()

            // ThunderHack runs Aura in tick HEAD: the short fall under a ceiling is still present here.
            // Continuous modes use the last accepted angle; Grim sends and verifies its angle around the hit.
            if (level.getEntity(target.id) !== target || !targetSelector.isValidTarget(target, maxReach,
                    if (flightTarget == null) fov.toFloat() else 360f, targets, throughWalls && !wallCheck, friendProtection)) {
                sprintResetProcessor.cancelPreparation()
                return@safeRun
            }
            if (!geometryReady) return@safeRun
            try {
                if (!attackExecutor.shouldPrepareAttack(target, maxReach, cMode, cps, cpsRandomization,
                        cpsSpread, onlyCrits, smartCrits, 0, sprintMode)) return@safeRun
                if (!attackExecutor.prepareAttack(target, maxReach)) return@safeRun
                attackExecutor.tryAttack(
                    target = target,
                    attackRange = maxReach,
                    clickMode = cMode,
                    cps = cps,
                    randomizeCps = cpsRandomization,
                    cpsSpread = cpsSpread,
                    onlyCrits = onlyCrits,
                    smartCrits = smartCrits,
                    sprintResetMode = sprintMode,
                    rayTrace = enforceRayTrace,
                    throughWalls = throughWalls
                ).also { if (it && flightTarget != null) MaceTargetModule.onSmash(target) }
            } finally {
                attackExecutor.cancelPreparation(releaseWeapon = false)
                when (attackExecutor.waitReason) {
                    AttackExecutor.WaitReason.CONTEXT, AttackExecutor.WaitReason.PRIORITY, AttackExecutor.WaitReason.RANGE,
                    AttackExecutor.WaitReason.WALL, AttackExecutor.WaitReason.ROTATION, AttackExecutor.WaitReason.SLOT ->
                        sprintResetProcessor.cancelPreparation()
                    else -> Unit
                }
            }
        }
    }

    @Commando
    fun onPreMovement(event: PlayerPreMovementEvent) {
        val player = mc.player ?: return
        if (!canUseContext(player) || currentTarget == null || !ActionCoordinator.canAct(this)) {
            sprintResetProcessor.reset()
            return
        }
        sprintResetProcessor.onPreMovement()
    }


}
