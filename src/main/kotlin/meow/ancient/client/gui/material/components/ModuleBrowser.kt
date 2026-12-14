package meow.ancient.client.gui.material.components

import meow.ancient.client.i18n.Language
import meow.ancient.client.i18n.tr
import meow.ancient.client.gui.material.ThemeManager
import meow.ancient.client.extensions.categories
import meow.ancient.client.gui.material.ClickGuiAnimation
import meow.ancient.client.gui.material.ClickGuiScreen
import meow.ancient.client.extensions.mc
import meow.ancient.client.util.render.RenderUtils
import meow.ancient.client.util.render.font.Fonts
import net.minecraft.client.input.MouseButtonEvent
import org.joml.Matrix4f

internal class ModuleBrowser {
    private val categoriesInOrder = categories.map(::CategoryPanel)
    private val layers = categoriesInOrder.toMutableList()
    private val theme = ThemePickerComponent()
    private var first = 0
    private var count = categories.size
    private var toolbarX = 0f
    private var toolbarY = 0f
    private var toolbarW = 0f
    private val languageW = 34f
    private val themeW = 146f - languageW - 6f
    private val languageX get() = toolbarX + toolbarW - languageW
    private val languageMenu = Dropdown(Language.entries.map { it.title }, { it == Language.current.title },
        minWidth = 56f) { title ->
        Language.current = Language.entries.first { it.title == title }
        ThemeManager.save()
    }
    private val searchW get() = toolbarW - themeW - languageW - 12f
    private val clearX get() = toolbarX + searchW - 14f
    var selected: ModuleComponent? = null
        private set
    val search = CustomTextField(maxLength = 64, hint = "Search modules    Ctrl+F") { filter(it.trim()) }

    private fun filter(query: String) {
        for (panel in layers) panel.filter(query)
        val match = categoriesInOrder.indexOfFirst { it.hasMatches }
        first = match.coerceIn(0, categories.size - count)
    }

    fun clearSearch() {
        search.blur()
        if (search.text.isEmpty()) return
        search.setText("")
        filter("")
    }

    private fun shown(panel: CategoryPanel) = categoriesInOrder.indexOf(panel) in first until first + count

    private fun panelAt(mx: Double, my: Double) = layers.lastOrNull { shown(it) && it.contains(mx, my) }

    fun render(matrix: Matrix4f, mx: Int, my: Int, dt: Float) {
        val frame = ClickGuiAnimation.frame()
        val sw = mc.window.guiScaledWidth.toFloat()
        val sh = mc.window.guiScaledHeight.toFloat()
        val gap = 6f
        count = ((sw - 6f) / (98f + gap)).toInt().coerceIn(1, categories.size)
        first = first.coerceAtMost(categories.size - count)
        val width = minOf(126f, (sw - 12f - gap * (count - 1)) / count)
        val start = (sw - width * count - gap * (count - 1)) / 2
        val top = (sh * 0.13f).coerceIn(39f, 85f)
        for ((i, panel) in categoriesInOrder.withIndex()) {
            if (i in first until first + count) {
                panel.layout(start + (i - first) * (width + gap), top + gap, width, sw, sh, i - first, frame, dt)
            }
        }
        val hovered = panelAt(mx.toDouble(), my.toDouble())
        for (panel in layers) {
            if (!shown(panel)) continue
            RenderUtils.currentGraphics?.nextStratum()
            panel.render(matrix, if (hovered === panel) mx else -1, if (hovered === panel) my else -1, dt)
        }
        RenderUtils.currentGraphics?.nextStratum()
        toolbarW = minOf(282f, sw - 48f)
        toolbarX = (sw - toolbarW) / 2
        toolbarY = (top * 0.5f - ROW * 0.5f).coerceAtMost(14f) + ClickGuiAnimation.toolbarOffset(frame)
        matrix.panel(toolbarX - 2f, toolbarY - 2f, searchW + 4f, ROW + 4f)
        search.setBounds(toolbarX, toolbarY, searchW - 14f, ROW)
        search.render(matrix, dt, drawBackground = false)
        if (search.text.isNotEmpty()) matrix.label("×", clearX + 3f, toolbarY + 7f, colors.primary, 9f)
        val themeX = languageX - themeW - 6f
        val themeEditor = ClickGuiScreen.activeColorPicker
        if (themeEditor != null) {
            themeEditor.x = themeX
            themeEditor.y = toolbarY + ROW
        }
        matrix.panel(themeX - 2f, toolbarY - 2f, (themeEditor?.width ?: themeW) + 4f, ROW + 4f + (themeEditor?.height ?: 0f))
        theme.render(matrix, themeX, toolbarY, themeW)
        if (themeEditor == null) {
            matrix.panel(languageX - 2f, toolbarY - 2f, languageW + 4f, ROW + 4f)
            matrix.label(Language.current.code, languageX + 6f, toolbarY + ROW / 2, colors.primary, 6.7f)
            matrix.arrow(languageX + languageW - 7f, toolbarY + ROW / 2, Dropdown.active === languageMenu)
        }
        if (count < categories.size) {
            for (direction in listOf(-1, 1)) {
                val left = if (direction < 0) toolbarX - 21f else toolbarX + toolbarW + 6f
                val available = first + direction in 0..categories.size - count
                matrix.panel(left, toolbarY, ROW, ROW)
                matrix.label(if (direction < 0) "‹" else "›", left + 5.5f, toolbarY + 7f,
                    if (available) colors.primary else colors.outline, 10f)
            }
        }
        if (search.text.isNotBlank() && layers.none { it.hasMatches }) {
            val message = tr("No matching modules")
            val w = minOf(sw - 12f, Fonts.google_sans_medium.width(message, 6.7f) + 16f)
            matrix.panel((sw - w) / 2, sh - 15f, w, 14f)
            matrix.label(message, (sw - w) / 2 + 8f, sh - 8f, colors.onSurfaceVariant, 6.7f, w - 16f)
        }
    }

    fun click(event: MouseButtonEvent, button: Int) {
        val mx = event.x()
        val my = event.y()
        CustomTextField.blurOutside(mx, my)
        if (button == 0 && inside(mx, my, toolbarX - 22f, toolbarY - 2f, toolbarW + 44f, ROW + 4f)) {
            selected?.releaseInput()
            when {
                inside(mx, my, languageX, toolbarY, languageW, ROW) ->
                    languageMenu.open(languageX, toolbarY, languageW, ROW)
                theme.click(mx, my) -> return
                inside(mx, my, clearX, toolbarY, 14f, ROW) -> clearSearch()
                search.mouseClicked(mx, my, button) -> return
                count < categories.size && mx < toolbarX -> page(-1)
                count < categories.size && mx > toolbarX + toolbarW -> page(1)
            }
            return
        }
        val panel = panelAt(mx, my)
        val next = panel?.click(mx, my, button)
        if (selected !== next) selected?.releaseInput()
        selected = next
        if (panel != null) {
            layers.remove(panel)
            layers.add(panel)
        }
        next?.click(mx, my, button, event.modifiers())
    }

    private fun page(delta: Int) {
        selected?.releaseInput()
        first = (first + delta).coerceIn(0, categories.size - count)
    }

    fun wheel(mx: Double, my: Double, delta: Double) {
        val panel = panelAt(mx, my)
        if (count < categories.size && (panel == null || mc.hasShiftDown())) {
            page(if (delta > 0) -1 else 1)
        } else {
            selected?.releaseInput()
            panel?.wheel(delta)
        }
    }

    fun drag(event: MouseButtonEvent, button: Int, dx: Double, dy: Double) {
        for (panel in layers) panel.drag(event.x(), event.y())
        search.mouseDragged(event.x(), button)
        selected?.drag(event.x(), event.y(), button, dx, dy)
    }

    fun release() {
        for (panel in layers) panel.release()
        search.mouseReleased(0)
        selected?.mouseUp(-1.0, -1.0, 0)
    }
}
