package meow.ancient.client.util.rotation

enum class MoveFixMode(val displayName: String) {
    SILENT("Silent"),
    STRICT("Strict"),
    TARGET("Target"),
    OFF("Off");

    companion object {
        val names = entries.map { it.displayName }

        fun fromName(name: String): MoveFixMode {
            return entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: SILENT
        }
    }
}
