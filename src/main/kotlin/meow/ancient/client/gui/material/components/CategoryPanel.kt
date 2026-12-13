package meow.ancient.client.gui.material.components

import meow.ancient.client.extensions.Category
import meow.ancient.client.gui.material.ClickGuiAnimation
import meow.ancient.client.util.render.ScissorUtil
import meow.ancient.module.ModuleManager
import org.joml.Matrix4f

internal class CategoryPanel(private val category: Category) {
    private val all = ModuleManager.getByCategory(category).map(::ModuleComponent)
    private var rows = all
    private val scroll = ScrollTrack()
    private var expanded = true
    private var x = 0f
    private var y = 0f
    private var width = 0f
    private var height = 0f
    private var grabX = 0f
    private var grabY = 0f
    private var dragging = false
    private var dx = 0f
    private var dy = 0f
    private var reveal: ModuleComponent? = null
    private val header = 21f
    private val body get() = y + header
    private val view get() = height - header - 4f
    val hasMatches get() = rows.isNotEmpty()

    fun filter(query: String) {
        scroll.reset()
        reveal = null
        rows = if (query.isEmpty()) all else all.filter {
            it.module.name.contains(query, true)
        }
        if (query.isNotEmpty() && hasMatches) expanded = true
    }

    fun layout(origin: Float, startY: Float, w: Float, screenW: Float, screenH: Float, index: Int, frame: Float, dt: Float) {
        width = w
        dx = dx.coerceIn(-origin + 4f, screenW - w - origin - 4f)
        dy = dy.coerceIn(33f - startY, screenH - 78f - startY)
        x = origin + dx
        y = startY + dy
        ClickGuiAnimation.offset(index, frame) { ox, oy ->
            x += ox
            y += oy
        }
        height = header
        if (!expanded || !hasMatches) return
        var scrollTarget = 0f
        var content = 0f
        for (entry in rows) {
            entry.measure(w - 11f, dt)
            if (entry === reveal) scrollTarget = content
            content += entry.height
        }
        height = minOf(content + header + 4f, screenH - startY - dy - 14f, 340f)
        scroll.layout(body, view, content)
        reveal?.let { scroll.reveal(scrollTarget, scrollTarget + minOf(view, it.height)) }
        if (reveal?.opening != true) reveal = null
        scroll.update(dt)
    }

    fun contains(mx: Double, my: Double) = inside(mx, my, x, y, width, height)

    fun render(matrix: Matrix4f, mx: Int, my: Int, dt: Float) {
        matrix.panel(x, y, width, height)
        matrix.label(category.displayName, x + 8f, y + 10f, if (hasMatches) colors.primary else colors.outline, 8f)
        if (!expanded || !hasMatches) return
        matrix.divider(x + 7f, body - 2f, width - 14f)
        val overBody = mx >= x && mx >= 0 && my >= 0 && my >= body && my < body + view && mx < x + width - 5f
        ScissorUtil.withScissor(x, body, width, view) {
            var row = body - scroll.offset
            for (entry in rows) {
                entry.top = row
                if (row + entry.height > body && row < body + view) {
                    entry.render(matrix, x + 4f, row, width - 11f, body, body + view,
                        mx, if (overBody) my else -1, dt)
                }
                row += entry.height
            }
        }
        scroll.render(matrix, x + width - 4f)
    }

    fun click(mx: Double, my: Double, button: Int): ModuleComponent? {
        reveal = null
        if (my < body) {
            if (button == 1) {
                expanded = !expanded
            } else if (button == 0) {
                dragging = true
                grabX = mx.toFloat() - dx
                grabY = my.toFloat() - dy
            }
            return null
        }
        if (!expanded || my >= body + view) return null
        if (button == 0 && mx >= x + width - 6f && scroll.press(my)) return null
        val row = rows.firstOrNull { my >= it.top && my < it.top + it.height } ?: return null
        if (my < row.top + row.header && !row.module.isExpanded) reveal = row
        return row
    }

    fun wheel(delta: Double) {
        reveal = null
        scroll.move(-delta.toFloat() * 32f)
    }

    fun drag(mx: Double, my: Double) {
        if (dragging) {
            dx = mx.toFloat() - grabX
            dy = my.toFloat() - grabY
        } else scroll.drag(my)
    }

    fun release() {
        dragging = false
        scroll.release()
    }
}
