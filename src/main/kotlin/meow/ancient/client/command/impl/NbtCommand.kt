package meow.ancient.client.command.impl

import com.mojang.blaze3d.Blaze3D
import meow.ancient.client.command.Command
import meow.ancient.client.config.ClientStorage
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.inventory.CreativeItems
import meow.ancient.client.util.other.ChatUtil
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.nbt.NbtOps
import net.minecraft.util.FileUtil
import net.minecraft.world.item.ItemStack
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

object NbtCommand : Command(
    name = "nbt",
    description = "Show or save the held item's NBT, or load a saved item in creative mode",
    syntax = "nbt <get | save <name> | load <name> | folder>"
) {
    private val directory get() = ClientStorage.root.toPath().resolve("nbt")
    private val namePattern = Regex("""[\p{L}\p{N}_-]+(?:\.[\p{L}\p{N}_-]+)*""")

    private fun validName(name: String): Boolean =
        name.length <= 64 && namePattern.matches(name) && FileUtil.isPathPartPortable(name)

    fun savedNames(): List<String> {
        val dir = directory
        if (!Files.isDirectory(dir, NOFOLLOW_LINKS)) return emptyList()
        return dir.toFile().listFiles().orEmpty().mapNotNull { file ->
            if (file.extension != "nbt" || !Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)) return@mapNotNull null
            file.nameWithoutExtension.takeIf(::validName)
        }.sorted()
    }

    override fun execute(args: Array<String>) {
        val action = args.firstOrNull()?.lowercase()
        when (action) {
            "get", "folder" -> if (args.size != 1) return sendUsage()
            "save", "load" -> {
                if (args.size != 2) return sendUsage()
                if (!validName(args[1])) return ChatUtil.error("Invalid NBT name. Use up to 64 letters, digits, underscores, hyphens or internal dots.")
                if (action == "load" && !CreativeItems.canEdit()) return
            }
            else -> return sendUsage()
        }

        try {
            if (action == "get") {
                val tag = heldTag() ?: return
                return ChatUtil.raw(tag.toString())
            }
            val dir = directory
            if (Files.isSymbolicLink(dir)) return ChatUtil.error("The NBT folder cannot be a symbolic link.")
            if (action == "folder") {
                Blaze3D.openPath(Files.createDirectories(dir))
                return
            }

            val name = args[1]
            val path = dir.resolve("$name.nbt")
            if (Files.exists(path, NOFOLLOW_LINKS) && !Files.isRegularFile(path, NOFOLLOW_LINKS)) {
                return ChatUtil.error("Invalid NBT file '$name'.")
            }
            if (action == "save") {
                save(path, heldTag() ?: return)
                ChatUtil.success("Saved item '$name'.")
            } else {
                if (!Files.exists(path, NOFOLLOW_LINKS)) return ChatUtil.error("No saved item named '$name'.")
                val tag = Files.newInputStream(path, NOFOLLOW_LINKS).use {
                    NbtIo.readCompressed(it, NbtAccounter.defaultQuota())
                }
                val level = mc.level ?: return
                val ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE)
                val stack = ItemStack.CODEC.parse(ops, tag).getOrThrow()
                if (stack.isEmpty) return ChatUtil.error("Saved item '$name' is empty.")
                if (CreativeItems.give(stack)) ChatUtil.success("Loaded item '$name'.")
            }
        } catch (_: Exception) {
            ChatUtil.error(when (action) {
                "get" -> "Unable to read the held item's NBT."
                "folder" -> "Unable to open the NBT folder."
                "save" -> "Unable to save item '${args[1]}'."
                else -> "Unable to load '${args[1]}'. Check that the file is readable, valid and within the NBT size limit."
            })
        }
    }

    private fun heldTag(): CompoundTag? {
        val stack = CreativeItems.held() ?: return null
        val level = mc.level ?: return null
        val ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE)
        return ItemStack.CODEC.encodeStart(ops, stack).getOrThrow() as CompoundTag
    }

    private fun save(path: Path, tag: CompoundTag) {
        val temp = Files.createTempFile(Files.createDirectories(path.parent), "item-", ".tmp")
        try {
            NbtIo.writeCompressed(tag, temp)
            Files.move(temp, path, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
