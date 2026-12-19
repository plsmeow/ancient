package meow.ancient.client.util.combat

import meow.ancient.client.extensions.mc
import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.inventory.SilentSwapUtil
import meow.ancient.client.util.rotation.MoveFixMode
import meow.ancient.event.EventManager
import meow.ancient.event.events.PacketReceiveEvent
import meow.ancient.event.events.PacketSentEvent
import meow.ancient.event.events.PlayerPreMovementEvent
import meow.ancient.module.modules.player.PacketMineProgress
import meow.ancient.module.modules.player.PacketMineModule
import meow.ancient.module.modules.player.PacketMineToolSpeed
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Holder
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import net.minecraft.network.protocol.game.ServerboundPunchPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.ai.attributes.Attribute
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import sweetie.evaware.flora.api.Commando
import kotlin.math.ceil

/** A single temporary terrain target. It does not alter PacketMine's manual targets/settings. */
class AuraTerrainMiner(private var owner: Any, private val actions: AuraActionQueue,
                       private val startAllowed: (BlockPos) -> Boolean = { true }) {
    enum class Status { IDLE, START, MINING, SLOT, FACE, ROTATION, CONFIRM }
    var status = Status.IDLE
        private set
    var confirmationFailures = 0
        private set
    private class Target(val player: LocalPlayer, val level: ClientLevel, val pos: BlockPos) {
        val progress = PacketMineProgress()
        var state = level.getBlockState(pos)
        var slot = -1
        var tool = ItemStack.EMPTY
        var packet = false
        var started = false
        var direction = Direction.UP
        var startNanos = 0L
        var delta = 0f
        var ready = false
        var confirmed = false
        var efficiency = 0.0
        var breakSpeed = player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED)
        var stopTick = 0
        fun current() = mc.player === player && mc.level === level && player.connection.connection.isConnected
    }

    private var target: Target? = null
    private var abort: Target? = null
    private var sending: Packet<*>? = null
    private var accepted = false
    private val toolSpeeds = HashMap<BlockState, FloatArray>()
    val active get() = target != null
    val position get() = target?.pos
    internal val holdsDestroyChannel get() = target?.let(::needsAbort) == true || abort?.current() == true
    val progress: Float get() = target?.let {
        when {
            it.confirmed || it.stopTick > 0 || it.progress.phase == PacketMineProgress.Phase.CONFIRM -> 1f
            it.packet -> it.progress.damage.coerceIn(0f, 1f)
            it.started -> ((mc.gameMode?.destroyStage ?: -1) + 1).coerceIn(0, 10) / 10f
            else -> 0f
        }
    } ?: 0f

    init { EventManager.register(this) }

    fun beginTick() { toolSpeeds.clear() }

    internal fun changeOwner(newOwner: Any) {
        if (owner == newOwner) return
        SilentSwapUtil.releasePreparedSlot(owner)
        owner = newOwner
        actions.changeOwner(newOwner)
    }

    fun estimatedMiningTicks(player: LocalPlayer, pos: BlockPos): Int {
        val level = mc.level ?: return Int.MAX_VALUE
        val state = level.getBlockState(pos)
        val slot = toolSlot(player, state, pos)
        if (slot < 0) return Int.MAX_VALUE
        val delta = cachedToolProgress(player, state, pos, slot)
        return if (delta > 0f) ceil(1.0 / delta).toInt().coerceAtLeast(1) else Int.MAX_VALUE
    }

    private fun toolProgress(player: LocalPlayer, state: BlockState, pos: BlockPos, tool: ItemStack): Float {
        val level = mc.level ?: return 0f
        fun attribute(type: Holder<Attribute>): Double {
            val actual = player.getAttribute(type) ?: return type.value().defaultValue
            return PacketMineToolSpeed.attributeValue(actual, type, player.mainHandItem, tool)
        }
        return PacketMineToolSpeed.progress(player, tool, state, state.getDestroySpeed(level, pos),
            attribute(Attributes.MINING_EFFICIENCY), attribute(Attributes.BLOCK_BREAK_SPEED))
    }

    private fun cachedToolProgress(player: LocalPlayer, state: BlockState, pos: BlockPos, slot: Int): Float {
        val speeds = toolSpeeds.getOrPut(state) { FloatArray(9) { Float.NaN } }
        return speeds[slot].takeUnless { it.isNaN() }
            ?: toolProgress(player, state, pos, player.inventory.getItem(slot)).also { speeds[slot] = it }
    }

    companion object {
        private var vanillaDepth = 0
        private var visibleMiningTool: ItemStack? = null
        private fun terrainHardness(hardness: Float) = hardness.isFinite() && hardness in 0f..3f
        @JvmStatic fun isVanillaCall() = vanillaDepth > 0

        @JvmStatic
        fun vanillaMiningAttribute(player: Player, attribute: Holder<Attribute>): Double {
            val visibleTool = visibleMiningTool
            if (visibleTool == null || player !== mc.player) return player.getAttributeValue(attribute)
            val actual = player.getAttribute(attribute) ?: return attribute.value().defaultValue
            return PacketMineToolSpeed.attributeValue(actual, attribute, visibleTool, player.mainHandItem)
        }

        private fun continueSilently(player: LocalPlayer, pos: BlockPos, direction: Direction): Boolean {
            val gameMode = mc.gameMode ?: return false
            val previousTool = visibleMiningTool
            visibleMiningTool = player.mainHandItem.takeIf { player.inventory.selectedSlot != SilentSwapUtil.serverSlot }
            return try {
                SilentSwapUtil.withServerSelection { vanilla { gameMode.continueDestroyBlock(pos, direction) } }
            } finally {
                visibleMiningTool = previousTool
            }
        }
        private fun <T> vanilla(action: () -> T): T {
            vanillaDepth++
            return try { action() } finally { vanillaDepth-- }
        }
    }

    fun keepVanillaMining(): Boolean = target?.let {
        !it.packet && needsAbort(it) && !isVanillaCall() && !mc.options.keyAttack.isDown
            && AnticheatManager.canUseContext(it.player)
    } == true

    fun canMine(player: LocalPlayer, pos: BlockPos, range: Double): Boolean {
        val level = mc.level ?: return false
        val state = level.getBlockState(pos)
        val gameMode = mc.gameMode ?: return false
        val reach = minOf(range, player.blockInteractionRange())
        return !state.isAir && !state.hasBlockEntity() && state.fluidState.isEmpty
            && terrainHardness(state.getDestroySpeed(level, pos)) && level.worldBorder.isWithinBounds(pos)
            && !player.blockActionRestricted(level, pos, gameMode.playerMode)
            && player.isAlive && !player.isSpectator && !player.isCreative && !player.isPassenger
            && player.abilities.mayBuild && player.eyePosition.distanceToSqr(
                meow.ancient.client.util.rotation.RotationUtil.getNearestPoint(player.eyePosition, AABB(pos))) <= reach * reach
            && toolSlot(player, state, pos) >= 0
    }

    fun hasTool(player: LocalPlayer, pos: BlockPos): Boolean = mc.level?.let {
        toolSlot(player, it.getBlockState(pos), pos) >= 0
    } == true

    private fun toolSlot(player: LocalPlayer, state: BlockState, pos: BlockPos): Int {
        val level = mc.level ?: return -1
        val selected = player.inventory.selectedSlot
        var bestSlot = -1
        var bestSpeed = 0f
        for (slot in 0..8) {
            val stack = player.inventory.getItem(slot)
            if (stack.isEmpty || stack.getDestroySpeed(state) <= 1f ||
                state.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(state) ||
                !stack.canDestroyBlock(state, level, pos, player)) continue
            val speed = cachedToolProgress(player, state, pos, slot)
            if (speed > bestSpeed || speed == bestSpeed && slot == selected) {
                bestSpeed = speed
                bestSlot = slot
            }
        }
        return bestSlot
    }

    fun select(pos: BlockPos): Boolean {
        val player = mc.player ?: return false
        val level = mc.level ?: return false
        if (target?.pos == pos) return true
        cancel()
        target = Target(player, level, pos.immutable())
        return true
    }

    fun cancel() {
        status = Status.IDLE
        val current = target ?: return
        target = null
        if (needsAbort(current)) abort = current
        SilentSwapUtil.releasePreparedSlot(owner)
    }

    private fun needsAbort(current: Target): Boolean = current.current() && current.started &&
        !current.confirmed && current.stopTick == 0 && current.progress.phase != PacketMineProgress.Phase.CONFIRM

    @Commando(priority = 127)
    fun onPreMovement(event: PlayerPreMovementEvent) {
        val current = abort ?: return
        abort = null
        if (!current.current()) return
        if (PacketMineModule.holdsDestroyChannel() ||
            mc.options.keyAttack.isDown && !PacketMineModule.interceptsMining()) return
        ActionCoordinator.withOwner(ActionCoordinator.resolveOwner(owner)) {
            if (current.packet) current.player.connection.send(ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, current.pos, current.direction))
            else vanilla { mc.gameMode?.stopDestroyBlock() }
        }
    }

    fun update(range: Double, packet: Boolean, rotations: Boolean, moveFix: MoveFixMode, wallCheck: Boolean = true) {
        val current = target ?: return
        status = if (current.started) Status.MINING else Status.START
        if (!current.current() || current.confirmed && current.level.getBlockState(current.pos).isAir
            || mc.options.keyAttack.isDown) {
            cancel()
            return
        }
        val timeout = ((current.player.connection.getPlayerInfo(current.player.uuid)?.latency ?: 150).coerceAtLeast(0) / 50 + 5).coerceIn(5, 80)
        if (!current.packet && current.stopTick > 0) {
            status = Status.CONFIRM
            if (current.player.tickCount - current.stopTick >= timeout) { confirmationFailures++; cancel() }
            return
        }
        if (PacketMineModule.holdsDestroyChannel()) return
        if (!canMine(current.player, current.pos, range)) { cancel(); return }
        if (current.started && current.packet != packet) { cancel(); return }
        current.packet = packet
        val player = current.player
        val state = current.level.getBlockState(current.pos)
        val slot = toolSlot(player, state, current.pos)
        val tool = player.inventory.getItem(slot)
        if (current.started && (state.block !== current.state.block || slot != current.slot
            || !ItemStack.isSameItemSameComponents(current.tool, tool))) { cancel(); return }
        val hit = actions.visibleHit(current.pos, range, wallCheck, rotations = rotations)
            ?: run { cancel(); status = Status.FACE; return }
        if (current.progress.timedOut(player.tickCount.toLong(), timeout.toLong())) { confirmationFailures++; cancel(); return }
        if (packet && current.progress.phase == PacketMineProgress.Phase.CONFIRM) {
            SilentSwapUtil.releasePreparedSlot(owner)
            status = Status.CONFIRM
            return
        }
        if (!SilentSwapUtil.prepareSlot(slot, 2, owner)) { status = Status.SLOT; return }
        if (packet) {
            if (!current.started) {
                current.efficiency = minOf(player.getAttributeValue(Attributes.MINING_EFFICIENCY),
                    PacketMineToolSpeed.attributeValue(player.getAttribute(Attributes.MINING_EFFICIENCY)!!,
                        Attributes.MINING_EFFICIENCY, player.mainHandItem, tool))
            }
            if (current.started) {
                current.delta = PacketMineToolSpeed.progress(player, tool, state, state.getDestroySpeed(current.level, current.pos),
                    current.efficiency, current.breakSpeed)
                current.ready = current.progress.advance(current.delta, player.tickCount.toLong())
                    && current.progress.enoughTime(System.nanoTime() - current.startNanos, current.delta, 1f)
            }
        }
        if (current.slot != slot || !ItemStack.isSameItemSameComponents(current.tool, tool)) {
            current.slot = slot
            current.tool = tool.copy()
        }
        current.state = state
        val aimed = actions.block(hit, range, rotations, moveFix, wallCheck = wallCheck) { actualHit ->
            if (target !== current || SilentSwapUtil.serverSlot != slot || PacketMineModule.holdsDestroyChannel()
                || !canMine(player, current.pos, range)
                || !ItemStack.isSameItemSameComponents(player.inventory.getItem(slot), current.tool)) return@block
            if (!current.started && !startAllowed(current.pos)) return@block
            current.direction = actualHit.direction
            if (packet) {
                if (!current.started) {
                    if (!send(current, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK)) return@block
                    current.started = true
                    status = Status.MINING
                    current.startNanos = System.nanoTime()
                    current.progress.start()
                } else if (current.ready) {
                    if (!send(current, ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK)) return@block
                    current.progress.stop(player.tickCount.toLong())
                    status = Status.CONFIRM
                }
            } else {
                if (!continueSilently(player, current.pos, actualHit.direction)) return@block
                if (current.level.getBlockState(current.pos).isAir) current.stopTick = player.tickCount
                current.started = current.stopTick != 0 || mc.gameMode?.isDestroying == true
                if (!current.started) return@block
                status = if (current.stopTick != 0) Status.CONFIRM else Status.MINING
            }
            player.swing(InteractionHand.MAIN_HAND, tool.attackAnimation, false)
            player.connection.send(ServerboundPunchPacket.INSTANCE)
        }
        if (!aimed) status = Status.ROTATION
    }

    private fun send(current: Target, action: ServerboundPlayerActionPacket.Action): Boolean {
        val gameMode = mc.gameMode ?: return false
        accepted = false
        try {
            gameMode.startPrediction(current.level) { sequence ->
                ServerboundPlayerActionPacket(action, current.pos, current.direction, sequence).also { sending = it }
            }
            return accepted
        } finally { sending = null }
    }

    @Commando
    fun onPacketSent(event: PacketSentEvent) {
        if (mc.isSameThread && event.packet === sending) accepted = true
    }

    @Commando
    fun onPacket(event: PacketReceiveEvent) {
        if (event.cancel) return
        val current = target ?: return
        fun block(pos: BlockPos, state: BlockState) {
            if (pos != current.pos) return
            mc.execute { if (target === current && current.current() && state.isAir) current.confirmed = true }
        }
        when (val packet = event.packet) {
            is ClientboundBlockUpdatePacket -> block(packet.pos, packet.blockState)
            is ClientboundSectionBlocksUpdatePacket -> packet.runUpdates { pos, state -> block(pos.immutable(), state) }
            is ClientboundUpdateAttributesPacket -> mc.execute {
                if (target !== current || !current.current() || packet.entityId != current.player.id
                    || SilentSwapUtil.serverSlot != current.slot) return@execute
                for (attribute in packet.values) {
                    val value = PacketMineToolSpeed.snapshotValue(attribute)
                    when (attribute.attribute()) {
                        Attributes.MINING_EFFICIENCY -> current.efficiency = value
                        Attributes.BLOCK_BREAK_SPEED -> current.breakSpeed = value
                        else -> Unit
                    }
                }
            }
        }
    }
}
