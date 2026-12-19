package meow.ancient.client.util.action

import meow.ancient.client.extensions.mc
import meow.ancient.client.util.inventory.SilentSwapUtil
import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.CrystalAuraModule
import meow.ancient.module.modules.combat.AnchorAuraModule
import meow.ancient.module.modules.combat.SurroundModule
import meow.ancient.module.modules.combat.SpearKillModule
import meow.ancient.module.modules.combat.AutoPotionModule
import meow.ancient.module.modules.combat.AutoWebModule
import meow.ancient.module.modules.combat.SelfTrapModule
import meow.ancient.module.modules.player.PacketMineModule
import meow.ancient.module.modules.player.WindPearlModule
import meow.ancient.module.modules.movement.PhaseModule
import meow.ancient.module.modules.movement.ScaffoldModule
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.Connection
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.GamePacketTypes
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.tags.ItemTags
import net.minecraft.world.InteractionHand
import java.util.concurrent.ConcurrentHashMap

object ActionCoordinator {
    private val state = ActionArbiter()
    private val walker = StackWalker.getInstance()
    private val owners = ConcurrentHashMap<String, ActionOwner>()
    private val manual = ActionOwner("Manual", ActionGroup.MANUAL, 1000)
    private val scope = ThreadLocal<ActionOwner>()
    private var player: LocalPlayer? = null
    private var level: ClientLevel? = null

    data class Snapshot(val preferred: String, val committed: String, val slotOwner: String,
        val lastBlocked: String, val blockedCount: Long)

    fun beginTick() {
        if (player !== mc.player || level !== mc.level) {
            state.reset()
            player = mc.player
            level = mc.level
        }
        state.beginTick()
        ClientDiagnostics.ensureInitialized()
    }

    fun resolveOwner(explicit: Any? = null): ActionOwner {
        if (explicit is ActionOwner) return explicit
        if (explicit is Module) return ownerFor(explicit.javaClass.name)
        scope.get()?.let { return it }
        return walker.walk { frames ->
            frames.limit(32).map { it.className }
                .filter { it.startsWith("meow.ancient.module.modules.") && it.substringAfterLast('.').contains("Module") && !it.substringAfterLast('.').startsWith("InventoryMoveModule") }
                .findFirst().map { ownerFor(it) }.orElse(manual)
        }
    }

    fun <T> withOwner(owner: ActionOwner, action: () -> T): T {
        val previous = scope.get()
        scope.set(owner)
        return try { action() } finally {
            if (previous == null) scope.remove() else scope.set(previous)
        }
    }

    private fun ownerFor(className: String): ActionOwner = owners.computeIfAbsent(className, ActionOwner::forModule)

    fun manualUseActive(): Boolean {
        val player = mc.player ?: return false
        if (AnticheatManager.canUseContext(player)) return false
        // SpearKill deliberately steers an already held spear; that use belongs to its combat action.
        if (SpearKillModule.isEnabled() && player.useItem.`is`(ItemTags.SPEARS)) return false
        return true
    }

    fun crystalTerrainOwner(): ActionOwner = ownerFor("meow.ancient.module.modules.combat.CrystalTerrainModule")
    fun boostedCrystalTerrainOwner(): ActionOwner = ownerFor("meow.ancient.module.modules.combat.CrystalTerrainBoostModule")

    private fun preferred(channel: ActionChannel): ActionOwner? {
        if (manualUseActive()) return manual
        if (WindPearlModule.isWaitingForSlot()) return resolveOwner(WindPearlModule)
        if (PhaseModule.isPreparingThrow()) return resolveOwner(PhaseModule)
        return when (channel) {
            ActionChannel.DESTROY -> when {
                PacketMineModule.hasPreparedAction() -> resolveOwner(PacketMineModule)
                CrystalAuraModule.hasBoostedTerrainAction() -> boostedCrystalTerrainOwner()
                else -> null
            }
            ActionChannel.INTERACTION -> when {
                AutoPotionModule.hasPendingAction() -> resolveOwner(AutoPotionModule)
                ScaffoldModule.hasPendingAction() -> resolveOwner(ScaffoldModule)
                SurroundModule.hasPendingAction() -> resolveOwner(SurroundModule)
                SelfTrapModule.hasPendingAction() -> resolveOwner(SelfTrapModule)
                SpearKillModule.isEnabled() && SpearKillModule.target != null &&
                    mc.player?.useItem?.`is`(ItemTags.SPEARS) == true -> resolveOwner(SpearKillModule)
                CrystalAuraModule.hasCombatAction() -> resolveOwner(CrystalAuraModule)
                AnchorAuraModule.hasPendingAction() -> resolveOwner(AnchorAuraModule)
                AutoWebModule.hasPendingAction() -> resolveOwner(AutoWebModule)
                else -> null
            }
        }
    }

    internal fun canMaintainMiningSlot(): Boolean = state.slotOwner == null && ActionChannel.entries.all {
        state.committed(it) == null && preferred(it) == null
    }

    fun canAct(owner: Any? = null): Boolean {
        if (!mc.isSameThread || mc.player == null || mc.level == null) return false
        val resolved = resolveOwner(owner)
        return canAct(resolved, resolved.channel)
    }

    private fun canAct(owner: ActionOwner, channel: ActionChannel): Boolean {
        if (owner != manual && !AnticheatManager.canUseContext()) return false
        return state.canAct(owner, preferred(channel), channel)
    }

    fun blockReason(owner: Any): String? {
        val resolved = resolveOwner(owner)
        return state.blockReason(resolved, preferred(resolved.channel))
    }

    internal fun canClaimSlot(owner: ActionOwner, slot: Int, serverSlot: Int) = state.canClaimSlot(owner, slot, serverSlot)

    internal fun claimSlot(owner: ActionOwner, slot: Int) { state.claimSlot(owner, slot) }

    private fun ensureSlot(owner: ActionOwner): Boolean {
        val player = mc.player ?: return false
        val serverSlot = SilentSwapUtil.serverSlot
        if (serverSlot == player.inventory.selectedSlot || state.usesSlot(owner, serverSlot)) return true
        return SilentSwapUtil.prepareSlot(player.inventory.selectedSlot, owner = owner)
    }

    @JvmStatic
    fun canSendPacket(connection: Connection, packet: Packet<*>): Boolean {
        if (!mc.isSameThread || mc.player?.connection?.connection !== connection) return true
        val channel = channel(packet) ?: return true
        val owner = resolveOwner()
        if (!canAct(owner, channel)) return false
        val offhand = when (packet) {
            is ServerboundUseItemPacket -> packet.hand() == InteractionHand.OFF_HAND
            is ServerboundUseItemOnPacket -> packet.hand() == InteractionHand.OFF_HAND
            else -> false
        }
        return channel == ActionChannel.DESTROY && owner.channel == ActionChannel.DESTROY || offhand || ensureSlot(owner)
    }

    @JvmStatic
    fun onPacketSent(connection: Connection, packet: Packet<*>) {
        if (!mc.isSameThread || mc.player?.connection?.connection !== connection) return
        val channel = channel(packet) ?: return
        state.commit(resolveOwner(), channel)
    }

    private fun channel(packet: Packet<*>): ActionChannel? {
        if (packet is ServerboundPlayerActionPacket) return when (packet.action) {
            ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
            ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
            ServerboundPlayerActionPacket.Action.CHANGE_DESTROY_DIRECTION -> ActionChannel.DESTROY
            ServerboundPlayerActionPacket.Action.STAB -> ActionChannel.INTERACTION
            else -> null
        }
        return when (packet.type()) {
            GamePacketTypes.SERVERBOUND_ATTACK, GamePacketTypes.SERVERBOUND_PUNCH,
            GamePacketTypes.SERVERBOUND_INTERACT, GamePacketTypes.SERVERBOUND_SPECTATOR_ACTION,
            GamePacketTypes.SERVERBOUND_USE_ITEM, GamePacketTypes.SERVERBOUND_USE_ITEM_ON -> ActionChannel.INTERACTION
            else -> null
        }
    }

    fun snapshot(): Snapshot = Snapshot(
        ActionChannel.entries.mapNotNull { preferred(it)?.name }.distinct().joinToString(" / ").ifEmpty { "None" },
        ActionChannel.entries.mapNotNull { state.committed(it)?.name }.distinct().joinToString(" / ").ifEmpty { "None" },
        state.slotOwner?.name ?: "None", state.lastBlocked, state.blockedCount
    )

    fun onSlotRestored() { state.releaseSlot() }
}
