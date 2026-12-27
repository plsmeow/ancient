package meow.ancient.client.command.impl

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.exceptions.CommandSyntaxException
import meow.ancient.client.command.Command
import meow.ancient.client.command.CommandManager
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.inventory.CreativeItems
import meow.ancient.client.util.other.ChatUtil
import net.minecraft.commands.arguments.item.ItemParser
import net.minecraft.core.component.DataComponentPatch
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtOps
import net.minecraft.nbt.TagParser
import net.minecraft.world.item.component.CustomData

object GiveCommand : Command(
    name = "give",
    description = "Give yourself an item in Creative mode or copy the held item's command",
    syntax = "give <item[components]> [count] | give copy"
) {
    override fun parseArguments(input: String) = arrayOf(input)

    override fun execute(args: Array<String>) {
        val input = args.singleOrNull()?.takeIf { it.isNotBlank() } ?: return sendUsage()
        if (input.equals("copy", true)) return copyHeld()
        if (!CreativeItems.canEdit()) return
        val level = mc.level ?: return
        val reader = StringReader(input)
        if (input.startsWith("@s ") || input.startsWith("@p ")) {
            reader.cursor = 2
            reader.skipWhitespace()
        }
        try {
            val stack = ItemParser(level.registryAccess()).parse(reader).createItemStack(1)
            if (reader.canRead() && reader.peek() == '{') {
                val tag = TagParser.parseCompoundAsArgument(reader)
                CustomData.update(DataComponents.CUSTOM_DATA, stack) { it.merge(tag) }
            }
            if (reader.canRead() && !reader.peek().isWhitespace()) return sendUsage()
            reader.skipWhitespace()
            val count = if (reader.canRead()) reader.readInt() else 1
            if (reader.canRead()) return sendUsage()
            val limit = stack.maxStackSize * 100
            if (count !in 1..limit) return ChatUtil.error("Item count must be between 1 and $limit.")
            if (CreativeItems.give(stack, count)) ChatUtil.success("Gave $count × ${stack.hoverName.string}.")
        } catch (e: CommandSyntaxException) {
            ChatUtil.error(e.message ?: "Invalid item or count.")
        }
    }

    private fun copyHeld() {
        val stack = CreativeItems.held() ?: return
        val level = mc.level ?: return
        val ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE)
        val patch = DataComponentPatch.CODEC.encodeStart(ops, stack.componentsPatch).getOrThrow() as CompoundTag
        val itemId = BuiltInRegistries.ITEM.getKey(stack.item)
        val components = if (patch.isEmpty) "" else patch.entrySet().joinToString(",", "[", "]") { (key, value) ->
            if (key.startsWith('!')) key else "$key=$value"
        }
        mc.keyboardHandler.clipboard = "${CommandManager.prefix}give $itemId$components ${stack.count}"
        ChatUtil.success("Copied the give command to the clipboard.")
    }
}
