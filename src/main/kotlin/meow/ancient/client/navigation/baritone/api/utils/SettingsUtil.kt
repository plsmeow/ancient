/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package meow.ancient.client.navigation.baritone.api.utils

import meow.ancient.client.config.ClientStorage
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.Settings
import meow.ancient.client.navigation.baritone.api.command.IBaritoneChatControl.Companion.FORCE_COMMAND_PREFIX
import net.minecraft.core.Holder
import net.minecraft.core.Vec3i
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.Rotation
import java.awt.Color
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.ArrayList
import java.util.Locale
import java.util.Objects
import java.util.function.Consumer
import java.util.function.Function
import java.util.regex.Pattern
import java.util.stream.Collectors
import java.util.stream.Stream

open class SettingsUtil {
    companion object {
        const val SETTINGS_DEFAULT_NAME = "settings.txt"
        private val SETTING_PATTERN = Pattern.compile("^(?<setting>[^ ]+) +(?<value>.+)")

        private fun isComment(line: String): Boolean = line.startsWith("#") || line.startsWith("//")
        private fun forEachLine(file: Path, consumer: Consumer<String>) {
            Files.newBufferedReader(file).use { scan ->
                while (true) {
                    val line = scan.readLine() ?: break
                    if (line.isEmpty() || isComment(line)) continue
                    consumer.accept(line)
                }
            }
        }

        @JvmStatic fun readAndApply(settings: Settings, settingsName: String) { tryReadAndApply(settings, settingsName) }

        @JvmStatic fun tryReadAndApply(settings: Settings, settingsName: String): Boolean {
            var success = true
            try {
                forEachLine(settingsByName(settingsName), Consumer { line ->
                    val matcher = SETTING_PATTERN.matcher(line)
                    if (!matcher.matches()) {
                        Helper.HELPER.logDirect("Invalid syntax in setting file: $line")
                        success = false
                        return@Consumer
                    }
                    var settingName = matcher.group("setting").lowercase(Locale.getDefault())
                    val settingValue = matcher.group("value")
                    if (settingName == "allowjumpat256") settingName = "allowjumpatbuildlimit"
                    try {
                        parseAndApply(settings, settingName, settingValue)
                    } catch (ex: Exception) {
                        Helper.HELPER.logDirect("Unable to parse line $line")
                        success = false
                        ex.printStackTrace()
                    }
                })
            } catch (_: NoSuchFileException) {
                Helper.HELPER.logDirect("Ancient navigation settings file not found, resetting.")
                success = false
            } catch (ex: Exception) {
                Helper.HELPER.logDirect("Exception while reading Ancient navigation settings, some settings may be reset to default values!")
                success = false
                ex.printStackTrace()
            }
            return success
        }

        @JvmStatic @Synchronized fun save(settings: Settings) { trySave(settings) }

        @JvmStatic @Synchronized fun trySave(settings: Settings): Boolean {
            try {
                Files.createDirectories(settingsByName(SETTINGS_DEFAULT_NAME).parent)
                Files.newBufferedWriter(settingsByName(SETTINGS_DEFAULT_NAME)).use { out ->
                    for (setting in modifiedSettings(settings)) {
                        out.write(settingToString(setting) + "\n")
                    }
                }
                return true
            } catch (ex: Exception) {
                Helper.HELPER.logDirect("Exception thrown while saving Ancient navigation settings!")
                ex.printStackTrace()
                return false
            }
        }

        private fun settingsByName(name: String): Path = ClientStorage.root.toPath().resolve("baritone").resolve(name)

        @JvmStatic fun modifiedSettings(settings: Settings): List<Settings.Setting<*>> {
            val modified = ArrayList<Settings.Setting<*>>()
            for (setting in settings.allSettings) {
                if (setting.value == null) {
                    println("NULL SETTING?${setting.getName()}")
                    continue
                }
                if (setting.isJavaOnly()) continue
                if (setting.value === setting.defaultValue) continue
                modified.add(setting)
            }
            return modified
        }

        @JvmStatic fun settingTypeToString(setting: Settings.Setting<*>): String = setting.getType().typeName
            .replace(Regex("(?:\\w+\\.)+(\\w+)"), "$1")

        @JvmStatic fun <T> settingValueToString(setting: Settings.Setting<T>, value: T): String {
            val parser = Parser.getParser(setting.getType())
                ?: throw IllegalStateException("Missing ${setting.getValueClass()} ${setting.getName()}")
            return parser.toString(setting.getType(), value)
        }

        @JvmStatic fun settingValueToString(setting: Settings.Setting<*>): String = settingValueToStringUnchecked(setting, setting.value)
        private fun settingValueToStringUnchecked(setting: Settings.Setting<*>, value: Any?): String = Parser.getParser(setting.getType())
            ?.toString(setting.getType(), value) ?: throw IllegalStateException("Missing ${setting.getValueClass()} ${setting.getName()}")
        @JvmStatic fun settingDefaultToString(setting: Settings.Setting<*>): String = settingValueToStringUnchecked(setting, setting.defaultValue)

        @JvmStatic fun maybeCensor(coord: Int): String = if (BaritoneAPI.getSettings().censorCoordinates.value) "<censored>" else coord.toString()
        @JvmStatic fun settingToString(setting: Settings.Setting<*>): String = if (setting.isJavaOnly()) setting.getName() else setting.getName() + " " + settingValueToString(setting)
        @Deprecated("") @JvmStatic fun javaOnlySetting(setting: Settings.Setting<*>): Boolean = setting.isJavaOnly()

        @JvmStatic fun isValidRoutingPrefix(prefix: String): Boolean {
            if (prefix.isEmpty() || prefix == FORCE_COMMAND_PREFIX || prefix.codePointCount(0, prefix.length) != 1) return false
            val codePoint = prefix.codePointAt(0)
            return codePoint != '/'.code && !Character.isWhitespace(codePoint) && !Character.isSpaceChar(codePoint) &&
                !Character.isISOControl(codePoint) && Character.getType(codePoint) != Character.FORMAT.toInt() && codePoint !in 0xD800..0xDFFF
        }

        @JvmStatic fun parseAndApply(settings: Settings, settingName: String, settingValue: String) {
            val setting = settings.byLowerName[settingName.lowercase(Locale.ROOT)] ?: throw IllegalStateException("No setting by that name")
            val intendedType = setting.getValueClass()
            val parser = Parser.getParser(setting.getType()) ?: throw IllegalStateException("Missing parser for ${setting.getType()}")
            val parsed = parser.parse(setting.getType(), settingValue)
            if (!intendedType.isInstance(parsed)) throw IllegalStateException("$parser parser returned incorrect type, expected $intendedType got $parsed which is ${parsed?.javaClass}")
            if (setting === settings.prefix) require(isValidRoutingPrefix(parsed as String)) {
                "The prefix must be one Unicode symbol, not whitespace, a control character, or '/'."
            }
            if (setting === settings.flySpeed) require((parsed as Double).isFinite() && parsed in 0.1..40.0) {
                "flySpeed must be finite and between 0.1 and 40 blocks per tick."
            }
            @Suppress("UNCHECKED_CAST")
            (setting as Settings.Setting<Any>).value = parsed!!
        }

        private interface ISettingParser<T> {
            fun parse(type: Type, raw: String): T
            fun toString(type: Type, value: T): String
            fun accepts(type: Type): Boolean
        }

        private enum class Parser(
            private val cla: Class<*>?,
            private val parser: Function<String, Any?>?,
            private val formatter: Function<Any?, String>?
        ) : ISettingParser<Any?> {
            DOUBLE(java.lang.Double::class.java, Function(java.lang.Double::parseDouble), Function(Objects::toString)),
            BOOLEAN(java.lang.Boolean::class.java, Function(java.lang.Boolean::parseBoolean), Function(Objects::toString)),
            INTEGER(java.lang.Integer::class.java, Function(java.lang.Integer::parseInt), Function(Objects::toString)),
            FLOAT(java.lang.Float::class.java, Function(java.lang.Float::parseFloat), Function(Objects::toString)),
            LONG(java.lang.Long::class.java, Function(java.lang.Long::parseLong), Function(Objects::toString)),
            STRING(String::class.java, Function<String, Any?> { it }, Function(Objects::toString)),
            MIRROR(Mirror::class.java, Function(Mirror::valueOf), Function { (it as Mirror).name }),
            ROTATION(Rotation::class.java, Function(Rotation::valueOf), Function { (it as Rotation).name }),
            COLOR(Color::class.java, Function { raw -> val parts = Pattern.compile(",").split(raw); Color(parts[0].toInt(), parts[1].toInt(), parts[2].toInt()) }, Function { v -> val c = v as Color; "${c.red},${c.green},${c.blue}" }),
            VEC3I(Vec3i::class.java, Function { raw -> val parts = Pattern.compile(",").split(raw); Vec3i(parts[0].toInt(), parts[1].toInt(), parts[2].toInt()) }, Function { v -> val p = v as Vec3i; "${p.x},${p.y},${p.z}" }),
            BLOCK(Block::class.java, Function { BlockUtils.stringToBlockRequired(it.trim()) }, Function { BlockUtils.blockToString(it as Block) }),
            ITEM(Item::class.java, Function { BuiltInRegistries.ITEM.get(Identifier.parse(it.trim())).map(Holder.Reference<Item>::value).orElse(null) }, Function { BuiltInRegistries.ITEM.getKey(it as Item).toString() }),
            LIST(null, null, null) {
                override fun parse(type: Type, raw: String): Any = Stream.of(*Pattern.compile(",").split(raw)).map { getParser((type as ParameterizedType).actualTypeArguments[0])!!.parse((type as ParameterizedType).actualTypeArguments[0], it) }.collect(Collectors.toList<Any>())
                override fun toString(type: Type, value: Any?): String {
                    val elementType = (type as ParameterizedType).actualTypeArguments[0]
                    val parser = getParser(elementType)!!
                    return (value as List<*>).stream().map { parser.toString(elementType, it) }.collect(Collectors.joining(","))
                }
                override fun accepts(type: Type): Boolean = List::class.java.isAssignableFrom(TypeUtils.resolveBaseClass(type))
            },
            MAPPING(null, null, null) {
                override fun parse(type: Type, raw: String): Any {
                    val keyType = (type as ParameterizedType).actualTypeArguments[0]
                    val valueType = type.actualTypeArguments[1]
                    val keyParser = getParser(keyType)!!
                    val valueParser = getParser(valueType)!!
                    return Stream.of(*Pattern.compile(",(?=[^,]*->)").split(raw)).map { Pattern.compile("->").split(it) }.collect(Collectors.toMap({ keyParser.parse(keyType, it[0]) }, { valueParser.parse(valueType, it[1]) }))
                }
                override fun toString(type: Type, value: Any?): String {
                    val keyType = (type as ParameterizedType).actualTypeArguments[0]
                    val valueType = type.actualTypeArguments[1]
                    val keyParser = getParser(keyType)!!
                    val valueParser = getParser(valueType)!!
                    return (value as Map<*, *>).entries.stream().map { keyParser.toString(keyType, it.key) + "->" + valueParser.toString(valueType, it.value) }.collect(Collectors.joining(","))
                }
                override fun accepts(type: Type): Boolean = Map::class.java.isAssignableFrom(TypeUtils.resolveBaseClass(type))
            };

            override fun parse(type: Type, raw: String): Any? {
                val parsed = parser!!.apply(raw)
                return Objects.requireNonNull(parsed)
            }
            override fun toString(type: Type, value: Any?): String = formatter!!.apply(value)
            override fun accepts(type: Type): Boolean = type is Class<*> && cla!!.isAssignableFrom(type)
            companion object {
                @JvmStatic fun getParser(type: Type): Parser? = values().firstOrNull { it.accepts(type) }
            }
        }
    }
}
