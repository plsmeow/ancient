package meow.ancient.module.modules.combat

import meow.ancient.client.extensions.COMBAT
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.client.util.inventory.ChestEquipmentSwap
import meow.ancient.client.util.inventory.InventoryActionSource
import meow.ancient.client.util.inventory.InventoryUtil
import meow.ancient.client.util.inventory.SilentSwapUtil
import meow.ancient.event.events.ClientDisconnectEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.combat.hitaura.ShieldBreakProcessor
import meow.ancient.module.modules.movement.InventoryMoveModule
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.registries.Registries
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.enchantment.Enchantments
import sweetie.evaware.flora.api.Commando

object AutoMaceModule : Module(
    name = "AutoMace",
    category = COMBAT
) {
    enum class MacePriority(val displayName: String) {
        NONE("None"),
        DENSITY("Density"),
        BREACH("Breach"),
        WIND("Wind")
    }

    enum class AttackPreparation {
        NONE, READY, WAITING
    }

    internal enum class ShieldStep { NONE, WAITING, SMASH }

    val force by boolean("No Delay", true)
    val syncHurtTime by boolean("Sync HurtTime", false, isVisible = { force })
    val macePriority by enum("Mace Priority", MacePriority.NONE, nameMapper = { it.displayName })
    val elytraHandling by boolean("Elytra Handling", false)
    val returnElytra by boolean("Return Elytra", false, isVisible = { elytraHandling })
    val returnDelay by number(
        "Return Delay", 0.0, 0.0, 10.0, step = 1.0, precision = 0, unit = "t",
        isVisible = { elytraHandling && returnElytra }
    )

    private val chestSwap = ChestEquipmentSwap()
    private var attackPlayer: LocalPlayer? = null
    private var previousSlot = -1
    private var chestSwapped = false
    private var chestSwappedThisAttack = false
    private var returnPlayer: LocalPlayer? = null
    private var returnAtTick = -1
    private var inventoryTransaction: InventoryActionSource? = null
    private var preparingInventory = false
    private var flightSwapTick = -1
    private data class ShieldSmash(val player: LocalPlayer, val target: LivingEntity, val axeTick: Int, val expiresAt: Int)
    private var shieldSmash: ShieldSmash? = null

    internal fun wantsShieldBreak(target: LivingEntity): Boolean =
        target is Player && mc.player?.isUsingItem == false && isSmashReady()

    internal fun shieldAxeSent(target: LivingEntity) {
        val player = mc.player ?: return
        if (!wantsShieldBreak(target) || !ShieldBreakProcessor.isTargetBlocking(target, player.position())) return
        val latency = player.connection.getPlayerInfo(player.uuid)?.latency?.coerceAtLeast(0) ?: 0
        val tick = player.tickCount
        shieldSmash = ShieldSmash(player, target, tick, tick + (latency / 50 + 4).coerceAtMost(24))
    }

    internal fun shieldStep(target: LivingEntity): ShieldStep {
        val smash = shieldSmash ?: return ShieldStep.NONE
        if (smash.target !== target) return ShieldStep.NONE
        if (!isCurrent(smash) || !isSmashReady()) {
            shieldSmash = null
            return ShieldStep.NONE
        }
        return if (smash.player.tickCount <= smash.axeTick || ShieldBreakProcessor.isShieldRaised(target)
            || force && syncHurtTime && target.hurtTime > 1) ShieldStep.WAITING else ShieldStep.SMASH
    }

    internal fun finishShieldCombo() { shieldSmash = null }

    private fun isCurrent(smash: ShieldSmash): Boolean =
        smash.player === mc.player && mc.level?.getEntity(smash.target.id) === smash.target
            && smash.player.isAlive && !smash.player.onGround() && smash.target.isAlive && smash.player.tickCount <= smash.expiresAt

    fun isForceReady(target: LivingEntity, ticksAhead: Int = 0): Boolean = force
        && (!syncHurtTime || target.hurtTime <= 1 + ticksAhead.coerceIn(0, 1))
        && isSmashReady()

    fun isSmashReady(): Boolean = readyMaceSlot() != -1

    fun readyMaceSlot(): Int {
        val player = mc.player ?: return -1
        return findReadyMaceSlot(player, player.fallDistance)
    }

    internal fun stageFlightSmash(player: LocalPlayer): Boolean {
        if (chestSwapped) return false
        val predictedFall = player.fallDistance + (-player.deltaMovement.y).coerceAtLeast(0.0)
        if (findReadyMaceSlot(player, predictedFall) < 0 || !chestSwap.equipChestplate()) return false
        chestSwapped = true
        flightSwapTick = player.tickCount
        returnPlayer = player
        returnAtTick = player.tickCount + 5
        return true
    }

    internal fun flightSmashReady(player: LocalPlayer): Boolean =
        flightSwapTick >= 0 && returnPlayer === player && player.tickCount > flightSwapTick &&
            !player.isFallFlying && !player.onGround() && player.fallDistance > 1.5 &&
            !player.getItemBySlot(EquipmentSlot.CHEST).`is`(Items.ELYTRA) && isSmashReady()

    internal fun finishFlightSmash(player: LocalPlayer) {
        if (flightSwapTick >= 0 && returnPlayer === player) {
            returnAtTick = minOf(returnAtTick, player.tickCount + 1)
        }
    }

    fun beforeAttack(): AttackPreparation {
        chestSwappedThisAttack = false
        val player = mc.player
        val maceSlot = if (player == null) -1 else findReadyMaceSlot(player, player.fallDistance)
        if (player == null || maceSlot == -1) {
            cancelPreparation()
            return AttackPreparation.NONE
        }
        val needsChestSwap = elytraHandling && player.isFallFlying
            && player.getItemBySlot(EquipmentSlot.CHEST).`is`(Items.ELYTRA)
        val chestSlot = if (needsChestSwap) InventoryUtil.findBestChestplateSlot() else -1
        if (needsChestSwap && chestSlot == -1) {
            cancelPreparation()
            return AttackPreparation.WAITING
        }
        val selectedSlot = SilentSwapUtil.serverSlot
        if ((selectedSlot != maceSlot || needsChestSwap) && !player.containerMenu.carried.isEmpty
            || needsChestSwap && player.containerMenu !== player.inventoryMenu) {
            cancelPreparation()
            return AttackPreparation.WAITING
        }
        val source = if (needsChestSwap) InventoryActionSource.INVENTORY
            else InventoryActionSource.HOTBAR
        if (source == InventoryActionSource.HOTBAR) cancelPreparation()
        if (!InventoryMoveModule.beginInventoryAction(source)) {
            preparingInventory = source == InventoryActionSource.INVENTORY
            return AttackPreparation.WAITING
        }
        preparingInventory = false
        inventoryTransaction = source
        try {
            if (needsChestSwap) {
                if (!chestSwap.equipChestplate(chestSlot)) return AttackPreparation.WAITING
                chestSwapped = true
                chestSwappedThisAttack = true
            }
            attackPlayer = player
            previousSlot = if (selectedSlot != maceSlot) selectedSlot else -1
            if ((previousSlot >= 0 || AnticheatManager.isSilentSwapNew) && !SilentSwapUtil.selectSlot(maceSlot)) {
                previousSlot = -1
                return AttackPreparation.WAITING
            }
            return AttackPreparation.READY
        } catch (failure: Throwable) {
            afterAttack(false)
            throw failure
        }
    }

    fun afterAttack(executed: Boolean) {
        try {
            try {
                restoreSelectedSlot()
            } finally {
                if (chestSwappedThisAttack) {
                    if (!executed) {
                        chestSwap.reset()
                        chestSwapped = false
                        returnPlayer = null
                        returnAtTick = -1
                    } else if (returnElytra) {
                        val player = mc.player
                        returnPlayer = player
                        returnAtTick = (player?.tickCount ?: 0) + returnDelay.toInt()
                        if (returnDelay.toInt() == 0) restoreChest()
                    }
                }
                chestSwappedThisAttack = false
            }
        } finally {
            val source = inventoryTransaction
            if (source != null) {
                inventoryTransaction = null
                InventoryMoveModule.endInventoryAction(source)
            }
        }
    }

    @Commando(priority = 11)
    fun onUpdate(event: PlayerUpdateEvent) {
        if (shieldSmash?.let { !isCurrent(it) } == true) finishShieldCombo()
        val player = mc.player
        if (returnPlayer != null && returnPlayer !== player) {
            chestSwap.reset()
            chestSwapped = false
            returnPlayer = null
            flightSwapTick = -1
            returnAtTick = -1
            return
        }
        if (returnAtTick >= 0 && player != null && player.tickCount >= returnAtTick) restoreChest()
    }

    @Commando
    fun onDisconnect(event: ClientDisconnectEvent) {
        finishShieldCombo()
        val player = attackPlayer
        if (!AnticheatManager.isSilentSwapNew && player != null && player === mc.player && previousSlot in 0..8) {
            player.inventory.selectedSlot = previousSlot
        }
        attackPlayer = null
        previousSlot = -1
        chestSwapped = false
        chestSwappedThisAttack = false
        returnPlayer = null
        returnAtTick = -1
        flightSwapTick = -1
        inventoryTransaction = null
        preparingInventory = false
    }

    override fun onDisable() {
        finishShieldCombo()
        cancelPreparation()
        try {
            afterAttack(false)
        } finally {
            chestSwap.reset()
            chestSwapped = false
            chestSwappedThisAttack = false
            returnPlayer = null
            returnAtTick = -1
            flightSwapTick = -1
        }
    }

    private fun cancelPreparation() {
        if (!preparingInventory) return
        preparingInventory = false
        InventoryMoveModule.cancelInventoryPreparation()
    }

    private fun restoreSelectedSlot() {
        val player = attackPlayer
        val slot = previousSlot
        attackPlayer = null
        previousSlot = -1
        if (player == null || player !== mc.player || slot !in 0..8) return
        if (player.connection.connection.isConnected) {
            SilentSwapUtil.restoreSlot(slot)
        } else if (!AnticheatManager.isSilentSwapNew) {
            player.inventory.selectedSlot = slot
        }
    }

    private fun restoreChest() {
        if (!chestSwapped || chestSwap.restoreElytra()) {
            chestSwapped = false
            returnPlayer = null
            returnAtTick = -1
            flightSwapTick = -1
        }
    }

    private fun findReadyMaceSlot(player: LocalPlayer, fallDistance: Double): Int {
        if (!isEnabled() || player.onGround() || fallDistance <= 1.5) return -1
        if (mc.level == null || !player.connection.connection.isConnected) return -1
        val diving = MaceTargetModule.isDiving()
        if (player.isFallFlying && !elytraHandling && !diving) return -1
        return findBestMaceSlot(player, nativeOnly = flightSwapTick >= 0 || diving)
    }

    private fun findBestMaceSlot(player: LocalPlayer, nativeOnly: Boolean): Int {
        val key = when (macePriority) {
            MacePriority.NONE -> null
            MacePriority.DENSITY -> Enchantments.DENSITY
            MacePriority.BREACH -> Enchantments.BREACH
            MacePriority.WIND -> Enchantments.WIND_BURST
        }
        val enchantment = key?.let { enchantmentKey ->
            mc.level?.registryAccess()?.lookup(Registries.ENCHANTMENT)?.orElse(null)?.get(enchantmentKey)?.orElse(null)
        }
        var bestSlot = -1
        var bestLevel = -1
        for (slot in 0 until 9) {
            val stack = player.inventory.getItem(slot)
            if (stack.isEmpty || (!stack.`is`(Items.MACE) && (nativeOnly || !stack.hoverName.string.contains("1.21 Mace")))) continue
            if (macePriority == MacePriority.NONE) return slot
            val level = enchantment?.let { EnchantmentHelper.getItemEnchantmentLevel(it, stack) } ?: 0
            if (level > bestLevel) {
                bestLevel = level
                bestSlot = slot
            }
        }
        return bestSlot
    }
}
