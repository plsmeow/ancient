package meow.ancient.client.command.impl

import meow.ancient.client.command.Command
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.inventory.CreativeItems
import meow.ancient.client.util.other.ChatUtil
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.enchantment.Enchantment
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.enchantment.ItemEnchantments

object EnchantCommand : Command(
    name = "enchant",
    description = "Set or remove enchantments on the held item in Creative mode",
    syntax = "enchant <id> <0-255> | enchant clear | enchant all <legal|all> <legal|max|0-255>"
) {
    private fun registry() = mc.level?.registryAccess()?.lookup(Registries.ENCHANTMENT)?.orElse(null)

    fun enchantmentIds(): List<String> = registry()?.keySet()?.map { it.toString() }?.sorted().orEmpty()

    override fun execute(args: Array<String>) {
        val action = args.firstOrNull()?.lowercase() ?: return sendUsage()
        val target = when {
            action == "clear" && args.size == 1 -> action
            action == "all" && args.size == 3 -> when (val scope = args[1].lowercase()) {
                "legal", "all" -> scope
                else -> return sendUsage()
            }
            action != "clear" && args.size == 2 -> action
            else -> return sendUsage()
        }
        if (!CreativeItems.canEdit()) return
        val held = CreativeItems.held() ?: return
        if (target == "clear") {
            val stack = held.copy()
            if (stack.has(DataComponents.ENCHANTMENTS)) stack.set(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY)
            if (stack.has(DataComponents.STORED_ENCHANTMENTS)) stack.set(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY)
            if (CreativeItems.replaceHeld(stack)) ChatUtil.success("Cleared all enchantments.")
            return
        }

        val token = args.last().lowercase()
        val numeric = token.toIntOrNull()?.takeIf { it in 0..Enchantment.MAX_LEVEL }
        val registry = registry() ?: return ChatUtil.error("Enchantment registry unavailable.")
        val enchantments = ItemEnchantments.Mutable(EnchantmentHelper.getEnchantmentsForCrafting(held))
        val message = if (target == "all" || target == "legal") {
            val level = when (token) {
                "legal" -> null
                "max" -> Enchantment.MAX_LEVEL
                else -> numeric ?: return ChatUtil.error("Expected legal, max, or an integer from 0 to 255.")
            }
            var count = 0
            registry.listElements().forEach { holder ->
                val enchantment = holder.value()
                if (target == "legal" && !enchantment.isSupportedItem(held)) return@forEach
                val desired = level ?: enchantment.maxLevel
                if (enchantments.getLevel(holder) != desired) {
                    enchantments.set(holder, desired)
                    count++
                }
            }
            if (count == 0) return ChatUtil.info("No matching enchantments to change.")
            if (level == 0) "Removed $count enchantments." else "Set $count enchantments."
        } else {
            val level = numeric ?: return ChatUtil.error("Enchantment level must be an integer from 0 to 255.")
            val id = Identifier.tryParse(target) ?: return ChatUtil.error("Invalid enchantment ID: $target")
            val holder = registry.get(id).orElse(null) ?: return ChatUtil.error("Unknown enchantment: $id")
            if (enchantments.getLevel(holder) == level) return ChatUtil.info("$id is already at level $level.")
            enchantments.set(holder, level)
            if (level == 0) "Removed $id." else "Set $id to level $level."
        }
        val stack = held.copy()
        EnchantmentHelper.setEnchantments(stack, enchantments.toImmutable())
        if (CreativeItems.replaceHeld(stack)) ChatUtil.success(message)
    }
}
