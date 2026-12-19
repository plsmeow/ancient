package meow.ancient.module.modules.combat.hitaura.rotation.impl

import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal object HumanizedProfileCache {
    class Snapshot(val profile: HumanizedProfile?, val error: String?)

    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "HumanizedProfileCache").apply { isDaemon = true }
    }
    private var lastFiles: Set<Path>? = null

    @Volatile
    var snapshot: Snapshot? = null
        private set

    fun start(directory: Path) {
        worker.scheduleWithFixedDelay({ refresh(directory) }, 0, 1, TimeUnit.SECONDS)
    }

    fun stop() {
        worker.shutdownNow()
    }

    private fun refresh(directory: Path) {
        val files = try {
            Files.list(directory).use { paths ->
                paths.filter { it.fileName.toString().startsWith("mouse-") && it.toString().endsWith(".csv") && Files.isRegularFile(it) }
                    .toList().toSet()
            }
        } catch (_: NoSuchFileException) {
            emptySet()
        } catch (e: Exception) {
            if (snapshot == null) snapshot = Snapshot(null, e.message ?: "Не удалось прочитать $directory")
            return
        }
        if (files == lastFiles) return
        val next = runCatching { HumanizedProfile.load(directory, files) }
        if (next.exceptionOrNull() is NoSuchFileException) return
        lastFiles = files
        snapshot = next.fold(
            onSuccess = { Snapshot(it, null) },
            onFailure = { Snapshot(null, it.message ?: "Не удалось загрузить записи из $directory") }
        )
    }
}
