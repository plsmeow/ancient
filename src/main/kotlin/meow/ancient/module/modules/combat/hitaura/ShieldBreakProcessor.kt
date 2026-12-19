package meow.ancient.module.modules.combat.hitaura

import meow.ancient.client.extensions.mc
import meow.ancient.client.util.anticheat.AnticheatManager
import meow.ancient.client.util.inventory.SilentSwapUtil
import net.minecraft.core.component.DataComponents
import net.minecraft.tags.ItemTags
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3

object ShieldBreakProcessor {
    fun isShieldRaised(target: LivingEntity): Boolean =
        target.isUsingItem && target.useItem.`is`(Items.SHIELD)

    fun isTargetBlocking(target: LivingEntity, attackerPosition: Vec3): Boolean {
        if (!target.isBlocking || !isShieldRaised(target)) return false
        val shield = target.useItem.get(DataComponents.BLOCKS_ATTACKS) ?: return false
        val relative = attackerPosition.subtract(target.position()).multiply(1.0, 0.0, 1.0).normalize()
        val facing = Vec3.directionFromRotation(0f, target.yHeadRot)
        val angle = Math.toDegrees(kotlin.math.acos(relative.dot(facing).coerceIn(-1.0, 1.0)))
        return shield.damageReductions().any { angle <= it.horizontalBlockingAngle() }
    }

    fun swapToAxe(axeSlot: Int): Int {
        val player = mc.player ?: return -1
        val previousSlot = SilentSwapUtil.serverSlot
        if (axeSlot == -1 || previousSlot == axeSlot) return -1
        if (!SilentSwapUtil.selectSlot(axeSlot) || mc.player !== player) return -1
        return previousSlot
    }

    fun swapBack(slot: Int) {
        if (slot !in 0..8) return
        val player = mc.player ?: return
        if (player.connection.connection.isConnected) {
            SilentSwapUtil.restoreSlot(slot)
        } else if (!AnticheatManager.isSilentSwapNew) {
            player.inventory.selectedSlot = slot
        }
    }

    fun findAxeInHotbar(): Int {
        val player = mc.player ?: return -1
        fun canDisable(slot: Int): Boolean {
            val stack = player.inventory.getItem(slot)
            return stack.`is`(ItemTags.AXES) && (stack.get(DataComponents.WEAPON)?.disableBlockingForSeconds() ?: 0f) > 0f
        }
        val serverSlot = SilentSwapUtil.serverSlot
        if (serverSlot in 0..8 && canDisable(serverSlot)) return serverSlot
        for (slot in 0..8) {
            if (slot != serverSlot && canDisable(slot)) return slot
        }
        return -1
    }
}
