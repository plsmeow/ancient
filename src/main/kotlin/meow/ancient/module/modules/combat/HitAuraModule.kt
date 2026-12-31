package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.combat.FallingPlayer
import meow.ancient.client.util.rotation.MoveFixMode
import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerPreMovementEvent
import meow.ancient.event.events.PacketReceiveEvent
import meow.ancient.event.events.PacketSentEvent
import net.minecraft.client.player.LocalPlayer
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.hitaura.*
import meow.ancient.module.modules.combat.hitaura.rotation.impl.SlothTestRotation
import meow.ancient.module.modules.movement.AirStuckModule
import meow.ancient.module.modules.movement.ElytraMotionModule
import meow.ancient.module.modules.movement.SpeedModule
import meow.ancient.module.setting.ActionSetting
import net.minecraft.network.protocol.game.ClientboundAnimatePacket
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import sweetie.evaware.flora.api.Commando

object HitAuraModule : Module(
    name = "HitAura",
    category = COMBAT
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
        TEST("Test"),
        TEST2("Test2"),
        NO_ROT("NoRot"),
        FUNTIME("Funtime"),
        GRIM_1204("Grim 1.20.4"),
        GRIM_FUN("GrimFun"),
        NEURO("Neuro"),
        HUMANIZED("Humanized"),
        HUMANIZE_V2("Humanize V2"),
        SLOTH_TEST("SlothTest");

        companion object {
            val names: List<String> = entries.map { it.displayName }
            fun fromName(name: String): RotationMode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: VANILLA
        }
    }

    enum class AimPointMode(val displayName: String) {
        MULTIPOINT("Multipoint"),
        LAZY("Lazy"),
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
        value = true
    )
    val targetMode by enum(
        name = "Target Mode",
        defaultValue = TargetMode.SINGLE,
        nameMapper = { it.displayName }
    )
    val priority by enum(
        name = "Priority",
        defaultValue = TargetPriority.DISTANCE,
        nameMapper = { it.displayName }
    )
    val fov by number(
        name = "FOV",
        value = 180.0,
        min = 15.0,
        max = 180.0,
        step = 1.0,
        precision = 0,
        unit = "°"
    )

    // Distances & RayTrace
    private val configuredAttackRange by number(
        name = "Attack Range",
        value = 3.0,
        min = 1.0,
        max = 6.0,
        step = 0.05,
        precision = 2,
        unit = "m"
    )
    val attackRange: Double
        get() = AirStuckModule.attackRangeOverride
            ?: if (rotationMode == RotationMode.GRIM_1204) configuredAttackRange.coerceAtMost(3.0) else configuredAttackRange

    val aimRange by number(
        name = "Aim Range",
        value = 1.0,
        min = 0.0,
        max = 6.0,
        step = 0.05,
        precision = 2,
        unit = "m"
    )
    val rayTrace by boolean(
        name = "RayTrace",
        value = true
    )
    val wallCheck by boolean(
        name = "WallCheck",
        value = true
    )
    val throughWalls get() = !wallCheck

    val breakShield by boolean(
        name = "Break Shield",
        value = true
    )

    val elytraTarget by boolean(
        name = "ElytraTarget",
        value = false
    )
    val elytraPredict by boolean(
        name = "Elytra Predict",
        value = true,
        isVisible = { elytraTarget }
    )
    private val elytraOvertakeDistance by number(
        name = "Predict",
        value = 3.0,
        min = 0.0,
        max = 4.25,
        step = 0.05,
        precision = 2,
        isVisible = { elytraTarget && elytraPredict }
    )

    val rotationMode by enum(
        name = "Rotation",
        defaultValue = RotationMode.VANILLA,
        nameMapper = { it.displayName }
    )
    val reverseRotate by boolean(
        name = "Reverse rotate",
        value = false,
        isVisible = { rotationMode != RotationMode.GRIM_1204 }
    )
    val clientLook by boolean(
        name = "ClientLook",
        value = false,
        isVisible = { rotationMode != RotationMode.GRIM_1204 }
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
    private val humanizedSmoothingSetting = number(
        name = "Humanized Smoothing",
        value = 0.6,
        min = 0.05,
        max = 1.0,
        step = 0.05,
        precision = 2,
        isVisible = { rotationMode == RotationMode.HUMANIZED }
    )
    val humanizedSmoothing by humanizedSmoothingSetting
    private val humanizedYawSwaySetting = number(
        name = "Humanized Yaw Sway",
        value = 1.0,
        min = 0.0,
        max = 5.0,
        step = 0.05,
        precision = 2,
        unit = "°",
        isVisible = { rotationMode == RotationMode.HUMANIZED }
    )
    val humanizedYawSway by humanizedYawSwaySetting
    private val humanizedPitchSwaySetting = number(
        name = "Humanized Pitch Sway",
        value = 0.22,
        min = 0.0,
        max = 2.0,
        step = 0.01,
        precision = 2,
        unit = "°",
        isVisible = { rotationMode == RotationMode.HUMANIZED }
    )
    val humanizedPitchSway by humanizedPitchSwaySetting
    private val humanizedSwayFrequencySetting = number(
        name = "Humanized Sway Frequency",
        value = 1.0,
        min = 0.1,
        max = 3.0,
        step = 0.05,
        precision = 2,
        isVisible = { rotationMode == RotationMode.HUMANIZED }
    )
    val humanizedSwayFrequency by humanizedSwayFrequencySetting
    private val humanizedSwayRangeSetting = number(
        name = "Humanized Sway Range",
        value = 6.0,
        min = 0.5,
        max = 30.0,
        step = 0.5,
        precision = 1,
        unit = "°",
        isVisible = { rotationMode == RotationMode.HUMANIZED }
    )
    val humanizedSwayRange by humanizedSwayRangeSetting

    init {
        register(ActionSetting("Reset Humanized Settings", action = {
            humanizedSmoothingSetting.reset()
            humanizedYawSwaySetting.reset()
            humanizedPitchSwaySetting.reset()
            humanizedSwayFrequencySetting.reset()
            humanizedSwayRangeSetting.reset()
        }, isVisible = { rotationMode == RotationMode.HUMANIZED }))
    }

    val aimPoint by enum(
        name = "Aim Point",
        defaultValue = AimPointMode.MULTIPOINT,
        nameMapper = { it.displayName }
    )
    val rotationSpeed by number(
        name = "Rot Speed",
        value = 75.0,
        min = 10.0,
        max = 180.0,
        step = 1.0,
        precision = 0,
        unit = "°",
        isVisible = {
            rotationMode != RotationMode.SNAP && rotationMode != RotationMode.GRIM_1204 &&
                rotationMode != RotationMode.NEURO && rotationMode != RotationMode.HUMANIZED &&
                rotationMode != RotationMode.HUMANIZE_V2 && rotationMode != RotationMode.SLOTH_TEST
        }
    )
    val moveFix by enum(
        name = "Move Fix",
        defaultValue = MoveFixMode.SILENT,
        nameMapper = { it.displayName },
        isVisible = { rotationMode != RotationMode.GRIM_1204 && !clientLook }
    )

    // Click Mode 1.8 / 1.9 & CPS & Randomization
    val clickMode by enum(
        name = "Click Mode",
        defaultValue = ClickMode.MODE_1_9,
        nameMapper = { it.displayName }
    )
    val cps by number(
        name = "CPS",
        value = 12.0,
        min = 1.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        isVisible = { clickMode == ClickMode.MODE_1_8 }
    )
    val cpsRandomization by boolean(
        name = "Randomization",
        value = true,
        isVisible = { clickMode == ClickMode.MODE_1_8 }
    )
    val cpsSpread by number(
        name = "Spread",
        value = 2.0,
        min = 0.5,
        max = 5.0,
        step = 0.5,
        precision = 1,
        isVisible = { clickMode == ClickMode.MODE_1_8 && cpsRandomization }
    )

    // Criticals & Sprint Reset
    val onlyCrits by boolean(
        name = "Only Crits",
        value = true
    )
    val smartCrits by boolean(
        name = "Smart Crits",
        value = true,
        isVisible = { onlyCrits }
    )


    // Modular processors
    val targetSelector = TargetSelector()
    val rotationProcessor = AuraRotationProcessor()
    val criticalProcessor = CriticalProcessor(thunderHackTiming = true)
    val clickerProcessor = ClickerProcessor(thunderHackTiming = true)
    val sprintResetProcessor = SprintResetProcessor()
    val attackExecutor = AttackExecutor(
        clickerProcessor = clickerProcessor,
        criticalProcessor = criticalProcessor,
        sprintResetProcessor = sprintResetProcessor,
        rotationProcessor = rotationProcessor
    )

    private val elytraAim = ElytraAim()
    internal var elytraPrediction: ElytraAim.Prediction? = null
        private set

    internal fun canPredictElytra(player: LocalPlayer, target: LivingEntity): Boolean =
        elytraTarget && elytraPredict && player.isFallFlying && target.isFallFlying && elytraAim.canPredict(player, target)

    val currentTarget: LivingEntity?
        get() = MaceTargetModule.controlledTarget() ?: targetSelector.currentTarget

    internal var moveFixTarget: LivingEntity? = null
        private set

    private fun shouldResetLegitSprint(player: LocalPlayer): Boolean {
        if (player.onGround() || player.isInLiquid || player.isSwimming || player.isUnderWater) return false
        if (player.fallDistance > 0.0 && sprintResetProcessor.isResettingSprint() &&
            player.getAttackStrengthScale(1.5f) > 0.92f) return true
        if (player.getAttackStrengthScale(2.5f) <= 0.92f) return false
        if (player.fallDistance <= 0.0 && player.deltaMovement.y > -0.003) return false
        return FallingPlayer.fromPlayer(player).findCollision(1) == null
    }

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
    fun onPacketReceive(event: PacketReceiveEvent) {
        val packet = event.packet as? ClientboundAnimatePacket ?: return
        if (event.cancel || packet.action != 0) return // Main-hand swing
        val level = mc.level ?: return
        mc.execute {
            if (event.cancel || mc.level !== level || !isEnabled()) return@execute
            val entity = level.getEntity(packet.id) as? LivingEntity ?: return@execute
            elytraAim.recordSwing(entity)
        }
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) {
        moveFixTarget = null
        attackExecutor.cancelPreparation()
        targetSelector.reset()
        rotationProcessor.reset()
        clickerProcessor.reset()
        attackExecutor.reset()
        criticalProcessor.reset()
        sprintResetProcessor.reset()
        elytraAim.reset()
        elytraPrediction = null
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
        moveFixTarget = null
        attackExecutor.cancelPreparation()
        targetSelector.reset()
        rotationProcessor.beginReturn(reverseRotate)
        clickerProcessor.reset()
        attackExecutor.reset()
        criticalProcessor.reset()
        sprintResetProcessor.reset()
        elytraAim.reset()
        elytraPrediction = null
    }

    fun onRotationTick() = rotationProcessor.tickReturn(reverseRotate)

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        moveFixTarget = null
        attackExecutor.cancelPreparation(releaseWeapon = false)
        elytraPrediction = null
        safeRun {
            if (!canUseContext(player)) {
                attackExecutor.cancelPreparation()
                targetSelector.reset()
                sprintResetProcessor.reset()
                rotationProcessor.reset()
                return@safeRun
            }

            sprintResetProcessor.onUpdate()
            if (!ActionCoordinator.canAct(this)) {
                attackExecutor.cancelPreparation()
                sprintResetProcessor.cancelPreparation()
                return@safeRun
            }

            val rotMode = rotationMode
            if (!rotationProcessor.prepareHumanized(rotMode)) {
                attackExecutor.cancelPreparation()
                targetSelector.reset()
                sprintResetProcessor.reset()
                rotationProcessor.beginReturn(reverseRotate)
                return@safeRun
            }
            val maxReach = attackRange
            val flightTarget = MaceTargetModule.controlledTarget()
            val elytraTargetActive = flightTarget == null && elytraTarget && player.isFallFlying
            val effectiveAimRange = maxOf(
                if (elytraTargetActive) Double.POSITIVE_INFINITY else maxReach + aimRange,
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
                rotationProcessor.beginReturn(reverseRotate)
                return@safeRun
            }
            if (flightTarget != null && !MaceTargetModule.isDivingAt(flightTarget)) {
                attackExecutor.cancelPreparation()
                sprintResetProcessor.cancelPreparation()
                rotationProcessor.beginReturn(reverseRotate)
                return@safeRun
            }
            val mayStrike = flightTarget == null || AutoMaceModule.flightSmashReady(player)

            val eyes = player.eyePosition
            if (ElytraMotionModule.shouldStop(player, target, eyes)) player.deltaMovement = Vec3.ZERO

            val pointMode = aimPoint
            val moveFixMode = moveFix
            if (moveFixMode == MoveFixMode.TARGET && !clientLook && rotMode != RotationMode.GRIM_1204) {
                moveFixTarget = target
            }
            val cMode = clickMode

            // Hold the selected weapon while it charges; swapping it back every tick restarts server charge.
            val weaponPrepared = if (mayStrike && (RotationUtil.getDistanceToBox(target) <= maxReach
                || TpAuraModule.getRenderPosition(target) != null)) attackExecutor.prepareWeapon(target)
            else {
                attackExecutor.cancelPreparation()
                false
            }

            val rotationWindow = attackExecutor.shouldPrepareAttack(
                target = target,
                attackRange = maxReach,
                clickMode = cMode,
                cps = cps,
                randomizeCps = cpsRandomization,
                cpsSpread = cpsSpread,
                onlyCrits = onlyCrits,
                smartCrits = smartCrits,
                ticksAhead = AttackTiming.SPRINT_PREPARATION_TICKS
            )
            val prediction = if (elytraTargetActive && elytraPredict && target.isFallFlying) {
                elytraAim.predict(player, target, elytraOvertakeDistance)
            } else null
            elytraPrediction = prediction

            rotationProcessor.processRotation(
                target = target,
                rotationMode = rotMode,
                aimPointMode = pointMode,
                rotationSpeed = rotationSpeed.toFloat(),
                moveFixMode = moveFixMode,
                shouldSnapNow = rotationWindow,
                clientLook = clientLook && rotMode != RotationMode.GRIM_1204,
                overrideAimPoint = prediction?.point,
                visibilityRange = effectiveAimRange,
                ticksToAttack = if (rotMode == RotationMode.SLOTH_TEST && weaponPrepared)
                    attackExecutor.ticksToAttack(target, maxReach, cMode, cps, cpsRandomization, cpsSpread,
                        SlothTestRotation.BRAKE_TICKS)
                else Int.MAX_VALUE
            )
            if (!mayStrike) {
                sprintResetProcessor.cancelPreparation()
                return@safeRun
            }

            val enforceRayTrace = !AirStuckModule.disablesRayTrace && !player.isFallFlying && when (rotMode) {
                RotationMode.NO_ROT -> false
                RotationMode.GRIM_1204, RotationMode.NEURO -> true
                else -> rayTrace
            }
            // Check the accepted pose; packet-only Grim checks its prepared ray before spoofing it.
            val geometryReady = attackExecutor.geometryReady(target, maxReach, enforceRayTrace, throughWalls)

            // ThunderHack runs Aura in tick HEAD: the short fall under a ceiling is still present here.
            // Continuous modes use the last accepted angle; Grim sends and verifies its angle around the hit.
            if (!geometryReady || level.getEntity(target.id) !== target || !targetSelector.isValidTarget(target, maxReach,
                    if (flightTarget == null) fov.toFloat() else 360f, targets, throughWalls && !wallCheck, friendProtection)) {
                sprintResetProcessor.cancelPreparation()
                return@safeRun
            }
            val configuredMode = SprintResetMode.fromName(AnticheatManager.sprintReset)
            val prepareSprint = weaponPrepared && when (configuredMode) {
                SprintResetMode.LEGIT -> shouldResetLegitSprint(player) && !attackExecutor.isBreakingShield(target)
                SprintResetMode.LB -> rotationWindow && !attackExecutor.isBreakingShield(target)
                    && criticalProcessor.shouldPrepareSprintReset(onlyCrits, smartCrits, AutoMaceModule.isSmashReady())
                    && attackExecutor.willClickNextTick(target, maxReach, cMode, cps, cpsRandomization, cpsSpread)
                SprintResetMode.OFF, SprintResetMode.PACKET -> false
            }
            val sprintMode = if (configuredMode == SprintResetMode.LEGIT && !prepareSprint) {
                SprintResetMode.OFF
            } else configuredMode
            sprintResetProcessor.prepareAttack(sprintMode, prepareSprint)
            try {
                if (!attackExecutor.shouldPrepareAttack(target, maxReach, cMode, cps, cpsRandomization,
                        cpsSpread, onlyCrits, smartCrits, 0, sprintMode)) return@safeRun
                if (!attackExecutor.prepareAttack(target, maxReach)) return@safeRun
                val breakingShield = attackExecutor.isBreakingShield(target)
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
                ).also { if (it && flightTarget != null && !breakingShield) MaceTargetModule.onSmash(target) }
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
