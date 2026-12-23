package meow.ancient.module.modules.movement

import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.extensions.MOVEMENT
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.action.ActionCoordinator
import meow.ancient.client.util.action.ActionOwner
import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.client.util.inventory.SilentSwapUtil
import meow.ancient.event.events.KeyPressEvent
import meow.ancient.event.events.PlayerUpdateEvent
import meow.ancient.module.Module
import meow.ancient.module.modules.player.PacketMineToolSpeed
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.component.DataComponents
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import net.minecraft.tags.ItemTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.Enchantments
import sweetie.evaware.flora.api.Commando

object SpearLungeModule : Module(
    name = "Spear Lunge",
    category = MOVEMENT
) {
    enum class LungeMode(val displayName: String) {
        BIND("Bind"),
        AUTO("Auto")
    }

    val mode by enum("Mode", LungeMode.BIND, nameMapper = { it.displayName })
    val bindKey by keybind("Bind Key", InputConstants.UNKNOWN.value, isVisible = { mode == LungeMode.BIND })
    val delay by number(
        "Delay", 100.0, 0.0, 2000.0, step = 10.0, precision = 0, unit = "ms",
        isVisible = { mode == LungeMode.AUTO }
    )

    private data class PendingLunge(
        val player: LocalPlayer,
        val spearSlot: Int,
        val owner: ActionOwner,
        val readyTick: Int
    )

    private val bindOwner = ActionOwner.forModule("SpearLungeBind")
    private var lastLunge = 0L
    private var pendingBindPlayer: LocalPlayer? = null
    private var pendingLunge: PendingLunge? = null

    override fun onEnable() {
        lastLunge = 0L
    }

    override fun onDisable() {
        lastLunge = 0L
        pendingBindPlayer = null
        val pending = pendingLunge
        pendingLunge = null
        if (pending != null) SilentSwapUtil.releasePreparedSlot(pending.owner)
    }

    @Commando
    fun onKey(event: KeyPressEvent) {
        if (event.cancel || event.action != InputConstants.PRESS || event.key == InputConstants.UNKNOWN.value) return
        if (mode != LungeMode.BIND || event.key != bindKey) return
        if (!InventoryMoveModule.acceptsModuleKey(event.key)) return
        val player = mc.player ?: return
        if (!canAct(player)) return
        if (pendingLunge != null) {
            event.suppressVanilla = true
            return
        }
        val slot = findSpearSlot(player)
        if (slot < 0) return
        if (ActionCoordinator.withOwner(bindOwner) { lunge(player, slot) }) {
            event.suppressVanilla = true
        } else if (event.suppressVanilla) {
            pendingBindPlayer = player
        }
    }

    @Commando(priority = 115)
    fun onUpdate(event: PlayerUpdateEvent) {
        val pendingSwap = pendingLunge
        if (pendingSwap != null) {
            val player = mc.player
            if (player == null || pendingSwap.player !== player || !canAct(player)) {
                pendingLunge = null
                SilentSwapUtil.releasePreparedSlot(pendingSwap.owner)
            } else if (player.tickCount >= pendingSwap.readyTick) {
                pendingLunge = null
                ActionCoordinator.withOwner(pendingSwap.owner) {
                    executeLunge(player, pendingSwap.spearSlot)
                }
            }
            return
        }
        val pending = pendingBindPlayer
        pendingBindPlayer = null
        if (pending != null && pending === mc.player && mode == LungeMode.BIND && canAct(pending)) {
            ActionCoordinator.withOwner(bindOwner) { lunge(pending) }
        }
        if (mode != LungeMode.AUTO) return
        val player = mc.player ?: return
        if (!canAct(player)) return
        val now = System.currentTimeMillis()
        if (now - lastLunge < delay.toLong()) return
        if (lunge(player)) lastLunge = now
    }

    private fun canAct(player: LocalPlayer): Boolean {
        if (mc.player !== player || !player.connection.connection.isConnected || player.isSpectator) return false
        return AnticheatManager.canUseContext(player)
    }

    private fun lunge(player: LocalPlayer, slot: Int = findSpearSlot(player)): Boolean {
        if (slot !in 0..8 || !hasLunge(player.inventory.getItem(slot))) return false
        if (pendingLunge != null) return false
        if (needsFastSlot(player)) {
            val fastSlot = findFastSlot(player, slot)
            val owner = ActionCoordinator.resolveOwner()
            if (fastSlot >= 0 && SilentSwapUtil.prepareSlot(fastSlot, 2, owner)) {
                pendingLunge = PendingLunge(player, slot, owner, player.tickCount + 1)
                return true
            }
        }
        return executeLunge(player, slot)
    }

    private fun executeLunge(player: LocalPlayer, slot: Int): Boolean {
        if (slot !in 0..8 || !hasLunge(player.inventory.getItem(slot))) return false
        val animation = player.inventory.getItem(slot).attackAnimation
        var executed = false
        SilentSwapUtil.withSlot(slot) {
            if (!isEnabled() || !canAct(player)) return@withSlot
            player.connection.send(
                ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STAB, BlockPos.ZERO, Direction.DOWN)
            )
            player.swing(InteractionHand.MAIN_HAND, animation, false)
            executed = true
        }
        return executed
    }

    private fun needsFastSlot(player: LocalPlayer): Boolean {
        val held = player.inventory.getItem(currentSlot(player))
        return attackSpeed(player, held) < Attributes.DEFAULT_ATTACK_SPEED - 0.001
    }

    private fun findFastSlot(player: LocalPlayer, spearSlot: Int): Int {
        val selected = currentSlot(player)
        for (slot in 0..8) {
            if (slot == selected || slot == spearSlot) continue
            if (player.inventory.getItem(slot).isEmpty) return slot
        }
        var bestSlot = -1
        var bestSpeed = Attributes.DEFAULT_ATTACK_SPEED - 0.001
        for (slot in 0..8) {
            if (slot == selected || slot == spearSlot) continue
            val speed = attackSpeed(player, player.inventory.getItem(slot))
            if (speed > bestSpeed) {
                bestSpeed = speed
                bestSlot = slot
            }
        }
        return bestSlot
    }

    private fun currentSlot(player: LocalPlayer): Int =
        SilentSwapUtil.serverSlot.takeIf { it in 0..8 } ?: player.inventory.selectedSlot

    private fun attackSpeed(player: LocalPlayer, stack: ItemStack): Double {
        if (stack.isEmpty) return Attributes.DEFAULT_ATTACK_SPEED
        val attribute = player.getAttribute(Attributes.ATTACK_SPEED) ?: return Attributes.DEFAULT_ATTACK_SPEED
        return PacketMineToolSpeed.attributeValue(attribute, Attributes.ATTACK_SPEED, player.mainHandItem, stack)
    }

    private fun findSpearSlot(player: LocalPlayer): Int {
        for (slot in 0..8) {
            if (hasLunge(player.inventory.getItem(slot))) return slot
        }
        return -1
    }

    private fun hasLunge(stack: ItemStack): Boolean {
        if (stack.isEmpty || !stack.`is`(ItemTags.SPEARS)) return false
        val enchantments = stack.get(DataComponents.ENCHANTMENTS) ?: return false
        return enchantments.keySet().any { it.`is`(Enchantments.LUNGE) }
    }
}
