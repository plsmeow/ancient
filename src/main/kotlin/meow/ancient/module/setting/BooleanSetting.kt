package meow.ancient.module.setting

import com.google.gson.JsonElement
import com.google.gson.JsonPrimitive

class BooleanSetting(
    name: String,
    defaultValue: Boolean,
    isVisible: () -> Boolean = { true }
) : Setting<Boolean>(name, defaultValue, defaultValue, isVisible) {

    fun toggle() {
        set(!value)
    }

    override fun serialize(): JsonElement = JsonPrimitive(value)

    override fun deserialize(element: JsonElement) {
        if (element.isJsonPrimitive && element.asJsonPrimitive.isBoolean) {
            set(element.asBoolean)
        }
    }
}
