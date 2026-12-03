package meow.ancient.client.navigation.baritone.selection

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.selection.ISelection
import meow.ancient.client.navigation.baritone.api.selection.ISelectionManager
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import java.util.LinkedList
import net.minecraft.core.Direction

open class SelectionManager(baritone: Baritone) : ISelectionManager {
    private val selections = LinkedList<ISelection>()
    private var selectionsArr = emptyArray<ISelection>()

    init {
        SelectionRenderer(baritone, this)
    }

    private fun resetSelectionsArr() {
        selectionsArr = selections.toArray(emptyArray<ISelection>())
    }

    @Synchronized
    override fun addSelection(selection: ISelection): ISelection {
        selections.add(selection)
        resetSelectionsArr()
        return selection
    }

    override fun addSelection(pos1: BetterBlockPos, pos2: BetterBlockPos): ISelection {
        return addSelection(Selection(pos1, pos2))
    }

    @Synchronized
    override fun removeSelection(selection: ISelection): ISelection {
        selections.remove(selection)
        resetSelectionsArr()
        return selection
    }

    @Synchronized
    override fun removeAllSelections(): Array<ISelection> {
        val selectionsArr = getSelections()
        selections.clear()
        resetSelectionsArr()
        return selectionsArr
    }

    override fun getSelections(): Array<ISelection> = selectionsArr

    @Synchronized
    override fun getOnlySelection(): ISelection? {
        if (selections.size == 1) {
            return selections.peekFirst()
        }
        return null
    }

    override fun getLastSelection(): ISelection? = selections.peekLast()

    @Synchronized
    override fun expand(selection: ISelection, direction: Direction, blocks: Int): ISelection? {
        val it = selections.listIterator()
        while (it.hasNext()) {
            val current = it.next()
            if (current === selection) {
                it.remove()
                it.add(current.expand(direction, blocks))
                resetSelectionsArr()
                return it.previous()
            }
        }
        return null
    }

    @Synchronized
    override fun contract(selection: ISelection, direction: Direction, blocks: Int): ISelection? {
        val it = selections.listIterator()
        while (it.hasNext()) {
            val current = it.next()
            if (current === selection) {
                it.remove()
                it.add(current.contract(direction, blocks))
                resetSelectionsArr()
                return it.previous()
            }
        }
        return null
    }

    @Synchronized
    override fun shift(selection: ISelection, direction: Direction, blocks: Int): ISelection? {
        val it = selections.listIterator()
        while (it.hasNext()) {
            val current = it.next()
            if (current === selection) {
                it.remove()
                it.add(current.shift(direction, blocks))
                resetSelectionsArr()
                return it.previous()
            }
        }
        return null
    }
}
