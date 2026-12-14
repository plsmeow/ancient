package meow.ancient.client.gui.material.components

import meow.ancient.client.i18n.localized
import meow.ancient.client.i18n.tr
import com.mojang.blaze3d.platform.InputConstants
import meow.ancient.client.config.ConfigManager
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.ScissorUtil
import meow.ancient.module.setting.MinecraftPickerCatalogs
import meow.ancient.module.setting.PickerCatalog
import meow.ancient.module.setting.PickerEntry
import meow.ancient.module.setting.Setting
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.MobCategory
import org.joml.Matrix4f

enum class TargetCategory(val title: String) {
    PLAYERS("Players"),
    MONSTERS("Monsters"),
    ANIMALS("Animals"),
    WATER_AND_AMBIENT("Water & Ambient"),
    MISC("Other");

    companion object {
        fun fromType(type: EntityType<*>?, id: String): TargetCategory {
            if (id == "minecraft:player") return PLAYERS
            if (type == null) return MISC
            return when (type.category) {
                MobCategory.MONSTER -> MONSTERS
                MobCategory.CREATURE, MobCategory.AXOLOTLS -> ANIMALS
                MobCategory.WATER_CREATURE, MobCategory.WATER_AMBIENT,
                MobCategory.UNDERGROUND_WATER_CREATURE, MobCategory.AMBIENT -> WATER_AND_AMBIENT
                else -> MISC
            }
        }
    }
}

class PickerWindow(val setting: Setting<Set<String>>, private val catalog: PickerCatalog<*>) {
    private val search = CustomTextField(hint = "Search name or ID") { refresh() }
    private val scroll = ScrollTrack()
    private val entries = ArrayList<PickerEntry<*>>()
    private val title get() = if (setting.name == catalog.title) setting.displayName else "${setting.displayName}  ·  ${tr(catalog.title)}"
    private val entities = catalog === MinecraftPickerCatalogs.entities
    private var group: TargetCategory? = null
    private val groups = Dropdown(listOf("All types") + TargetCategory.entries.map { it.title },
        { it == (group?.title ?: "All types") }) { title ->
        group = TargetCategory.entries.find { it.title == title }
        refresh()
    }
    private var selectedOnly = false
    private var selection: Set<String>? = null
    private var x = 0f
    private var y = 0f
    private var width = 0f
    private var height = 0f
    private var dragX = 0f
    private var dragY = 0f
    private var moving = false
    private var cursor = -1
    var closed = false
        private set
    private val step = 21f
    private val listY get() = y + 64f
    private val listHeight get() = height - 71f
    private val columns get() = if (width >= 293f) 2 else 1
    private val cellWidth get() = (width - 18f) / columns
    private val searchWidth get() = width - if (entities) 113f else 16f

    init {
        width = minOf(355f, mc.window.guiScaledWidth - 14f)
        height = minOf(270f, mc.window.guiScaledHeight - 14f)
        x = (mc.window.guiScaledWidth - width) / 2
        y = (mc.window.guiScaledHeight - height) / 2
        refresh()
    }

    private fun refresh(reset: Boolean = true) {
        selection = setting.value
        val query = search.text.trim().lowercase()
        entries.clear()
        for (entry in catalog.entries) {
            if (selectedOnly && entry.id !in setting.value || !entry.matches(query)) continue
            if (group != null && TargetCategory.fromType(entry.value as? EntityType<*>, entry.id) != group) continue
            entries.add(entry)
        }
        if (group == null) for (id in setting.value) {
            if (catalog.find(id) != null) continue
            val missing = PickerEntry<Any>(id, tr("Missing registry entry"), null, null)
            if (missing.matches(query)) entries.add(missing)
        }
        if (reset) {
            scroll.reset()
            cursor = -1
        }
        cursor = minOf(cursor, entries.lastIndex)
        layout()
    }

    private fun layout() {
        x = x.coerceIn(0f, mc.window.guiScaledWidth - width)
        y = y.coerceIn(0f, mc.window.guiScaledHeight - height)
        search.setBounds(x + 8f, y + 23f, searchWidth - 14f, 16f)
        scroll.layout(listY, listHeight, ((entries.size + columns - 1) / columns) * step)
    }

    private fun change(ids: Set<String>) {
        setting.set(ids)
        refresh(false)
    }

    private fun toggle(index: Int) {
        val id = entries.getOrNull(index)?.id ?: return
        change(if (id in setting.value) setting.value - id else setting.value + id)
    }

    fun render(matrix: Matrix4f, mouseX: Int, mouseY: Int, dt: Float) {
        if (selection !== setting.value) refresh(false)
        scroll.update(dt)
        val mx = mouseX.toDouble()
        val my = mouseY.toDouble()
        RenderUtils.currentGraphics?.nextStratum()
        RenderUtils.rect(matrix, 0f, 0f, mc.window.guiScaledWidth.toFloat(), mc.window.guiScaledHeight.toFloat(),
            colors.scrim.alpha(88).fade(backgroundOpacity), popup)
        matrix.panel(x, y, width, height, true)
        matrix.label(title, x + 9f, y + 11f, colors.primary, 8f, width - 39f, true)
        matrix.label("×", x + width - 15f, y + 11f, colors.onSurfaceVariant, 11f, overlay = true)
        search.render(matrix, dt, popup = true)
        if (search.text.isNotEmpty()) matrix.label("×", x + searchWidth - 3f, y + 31f, colors.primary, 9f, overlay = true)
        if (entities) {
            RenderUtils.roundedRect(matrix, x + width - 100f, y + 23f, 92f, 16f, colors.surfaceContainer, 2.5f, popup)
            matrix.label(tr(group?.title ?: "All types"), x + width - 95f, y + 31f, colors.primary, overlay = true)
            matrix.arrow(x + width - 15f, y + 31f, Dropdown.active === groups)
        }
        matrix.label(tr("Browse"), x + 10f, y + 51f, if (!selectedOnly) colors.primary else colors.onSurfaceVariant, overlay = true)
        matrix.label("${tr("Selected")} (${setting.value.size})", x + 50f, y + 51f,
            if (selectedOnly) colors.primary else colors.onSurfaceVariant, overlay = true)
        matrix.label(localized("${entries.size} matches", "Найдено: ${entries.size}"), x + width - 165f, y + 51f, colors.outline, 6.4f, 58f, true)
        if (!selectedOnly) matrix.label(tr("Select all"), x + width - 95f, y + 51f, colors.primary, overlay = true)
        matrix.label(tr("Clear list"), x + width - 45f, y + 51f, colors.error, overlay = true)
        matrix.divider(x + 8f, y + 60f, width - 16f, true)
        ScissorUtil.withScissor(x + 7f, listY, width - 17f, listHeight) {
            if (entries.isEmpty()) matrix.label(tr("No matches"), x + 12f, listY + 12f, colors.onSurfaceVariant, overlay = true)
            val first = (scroll.offset / step).toInt() * columns
            val end = minOf(entries.size, first + ((listHeight / step).toInt() + 2) * columns)
            for (index in first until end) {
                val entry = entries[index]
                val left = x + 7f + index % columns * cellWidth
                val top = listY + (index / columns) * step - scroll.offset
                val on = entry.id in setting.value
                val hot = index == cursor || inside(mx, my, left, top, cellWidth, step)
                if (on || hot) RenderUtils.roundedRect(matrix, left, top + 0.5f, cellWidth - 2f, step - 1f,
                    if (on) colors.primary.alpha(if (hot) 38 else 22) else colors.stateHover, 2f, popup)
                val preview = if (mc.level != null) entry.preview else null
                if (preview != null) RenderUtils.currentGraphics?.let { preview.render(it, (left + 3f).toInt(), (top + 3f).toInt(), 15) }
                val pad = if (preview == null) 5f else 22f
                val textWidth = cellWidth - pad - 7f
                matrix.label(entry.label, left + pad, top + 6.2f, if (on) colors.primary else colors.onSurfaceVariant.fade(0.82f), FONT, textWidth, true)
                matrix.label(entry.id, left + pad, top + 14.5f, colors.onSurfaceVariant.fade(0.72f), 5.9f, textWidth, true)
            }
        }
        scroll.render(matrix, x + width - 6f, true)
    }

    fun mouseClicked(event: MouseButtonEvent, button: Int) {
        val mx = event.x()
        val my = event.y()
        if (!inside(mx, my, x, y, width, height)) return close()
        if (button != 0) return
        cursor = -1
        when {
            my < y + 21f && mx >= x + width - 22f -> close()
            my < y + 21f -> {
                moving = true
                dragX = mx.toFloat() - x
                dragY = my.toFloat() - y
            }
            search.mouseClicked(mx, my, button) -> return
            inside(mx, my, x + searchWidth - 6f, y + 23f, 14f, 16f) -> {
                search.setText("")
                search.focus()
                refresh()
            }
            entities && inside(mx, my, x + width - 100f, y + 23f, 92f, 16f) ->
                groups.open(x + width - 100f, y + 23f, 92f, 16f)
            inside(mx, my, x, y + 42f, width, 18f) -> when {
                mx < x + 117f -> {
                    selectedOnly = mx >= x + 45f
                    refresh()
                }
                mx >= x + width - 50f -> change(setting.value - entries.map { it.id }.toSet())
                !selectedOnly && mx >= x + width - 100f -> change(setting.value + entries.map { it.id })
            }
            inside(mx, my, x + width - 10f, listY, 10f, listHeight) -> scroll.press(my)
            inside(mx, my, x + 7f, listY, width - 18f, listHeight) -> {
                val row = ((my - listY + scroll.offset) / step).toInt()
                val col = ((mx - x - 7f) / cellWidth).toInt()
                toggle(row * columns + col)
            }
        }
    }

    fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double) {
        if (inside(mouseX, mouseY, x, y, width, height)) {
            cursor = -1
            scroll.move(-delta.toFloat() * step * 2f)
        }
    }

    fun mouseDragged(event: MouseButtonEvent, button: Int) {
        if (button != 0) return
        if (moving) {
            x = event.x().toFloat() - dragX
            y = event.y().toFloat() - dragY
            layout()
        } else {
            scroll.drag(event.y())
            search.mouseDragged(event.x(), button)
        }
    }

    fun mouseReleased(event: MouseButtonEvent) {
        moving = false
        scroll.release()
        search.mouseReleased(event.button())
    }

    fun keyPressed(event: KeyEvent) {
        when (event.key()) {
            InputConstants.KEY_ESCAPE -> close()
            InputConstants.KEY_UP, InputConstants.KEY_DOWN -> if (entries.isNotEmpty()) {
                val delta = if (event.key() == InputConstants.KEY_DOWN) 1 else -1
                cursor = (cursor + delta).coerceIn(entries.indices)
                val start = cursor / columns * step
                scroll.reveal(start, start + step)
            }
            InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> toggle(cursor.coerceAtLeast(0))
            else -> search.keyPressed(event.key(), event.keycode(), event.modifiers())
        }
    }

    fun charTyped(event: CharacterEvent) { search.charTyped(event) }
    fun focusSearch() = search.focus()

    fun close() {
        if (closed) return
        closed = true
        search.blur()
        ConfigManager.saveCurrentConfig()
    }
}
