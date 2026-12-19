package meow.ancient.client.config

import meow.ancient.client.extensions.mc
import java.io.File
import java.nio.file.Files

object ClientStorage {
    val root: File by lazy {
        val os = System.getProperty("os.name", "").lowercase()
        val dir = when {
            os.contains("win") -> {
                val localApp = System.getenv("LOCALAPPDATA")
                    ?: System.getenv("APPDATA")
                    ?: System.getProperty("user.home")
                File(localApp, "Microsoft/Windows/.ancient")
            }
            os.contains("mac") -> {
                File(System.getProperty("user.home"), ".config/.ancient")
            }
            else -> {
                val configHome = System.getenv("XDG_CONFIG_HOME")
                if (!configHome.isNullOrBlank()) {
                    File(configHome, ".ancient")
                } else {
                    File(System.getProperty("user.home"), ".config/.ancient")
                }
            }
        }
        if (!dir.exists()) {
            dir.mkdirs()
            if (os.contains("win")) {
                runCatching {
                    Files.setAttribute(dir.toPath(), "dos:hidden", true)
                }
            }
        }
        migrateLegacyData(dir)
        dir
    }

    val configsDir: File
        get() = File(root, "configs").also { if (!it.exists()) it.mkdirs() }

    val mouseRecordingsDir get() = root.toPath().resolve("mouse-recordings")

    private fun migrateLegacyData(newRoot: File) {
        val oldDir = runCatching { File(mc.gameDirectory, "ancient") }.getOrNull() ?: return
        if (!oldDir.exists() || !oldDir.isDirectory) return

        val oldConfigs = File(oldDir, "configs")
        val newConfigs = File(newRoot, "configs")
        if (oldConfigs.exists() && oldConfigs.isDirectory && (!newConfigs.exists() || newConfigs.listFiles().isNullOrEmpty())) {
            newConfigs.mkdirs()
            oldConfigs.listFiles()?.forEach { file ->
                runCatching { file.copyTo(File(newConfigs, file.name), overwrite = false) }
            }
        }

        listOf("friends.json", "targets.json", "staff.json", "macros.json", "theme.json").forEach { name ->
            val oldFile = File(oldDir, name)
            val newFile = File(newRoot, name)
            if (oldFile.exists() && !newFile.exists()) {
                runCatching { oldFile.copyTo(newFile, overwrite = false) }
            }
        }
    }
}
