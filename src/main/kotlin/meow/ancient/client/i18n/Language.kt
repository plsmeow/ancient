package meow.ancient.client.i18n

enum class Language(val code: String, val title: String) {
    EN("EN", "English"), RU("RU", "Русский");

    companion object {
        @Volatile var current = EN
    }
}

// The first column holds stable config values. Optional third column overrides English.
private val labels = buildMap {
    val stream = requireNotNull(Language::class.java.getResourceAsStream("/assets/ancient/i18n/labels.tsv"))
    stream.bufferedReader().useLines { lines ->
        lines.filter { it.isNotBlank() }.forEach { line ->
            val columns = line.split('\t')
            val key = columns.first()
            require(put(key, (columns.getOrNull(2) ?: key) to columns[1]) == null) { "Duplicate label: $key" }
        }
    }
}

fun tr(key: String, language: Language = Language.current): String {
    val label = labels[key] ?: return key
    return if (language == Language.RU) label.second else label.first
}

fun localized(english: String, russian: String) = if (Language.current == Language.RU) russian else english

internal fun settingLabel(module: String, key: String): String = when {
    module == "HUD" && key == "RayTrace" -> tr("HUD.RayTrace")
    module == "Tags" && key == "Totem Pops" -> tr("Totem counter")
    module == "ClientSounds" && key == "Pitch" -> tr("Sound pitch")
    else -> tr(key)
}

// Preset and bypass names are shared with configs and community guides.
private val namedModes = setOf(
    "Aim Assist", "Criticals", "ElytraBooster", "Flight", "High Jump", "NoSlow",
    "Phase", "Speed", "Velocity", "WindCharge Abuse"
)
private val namedTechniques = setOf(
    "Rotation", "Move Fix", "MoveFix", "Sprint Reset", "Swap Bypass", "Teleport Type", "TP Mode", "Bypass Mode"
)

internal fun optionLabel(module: String, setting: String, value: String): String = when {
    value == "Off" || value == "None" -> tr(value)
    setting in namedTechniques -> value
    setting == "Mode" && module in namedModes -> value
    module == "SwingAnimations" && setting == "Мод" -> value
    module == "MaceKill" && value == "Custom" -> localized("Custom", "Свой режим")
    else -> tr(value)
}
