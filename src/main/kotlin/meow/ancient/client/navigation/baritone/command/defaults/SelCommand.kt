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

package meow.ancient.client.navigation.baritone.command.defaults

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.IBaritone
import meow.ancient.client.navigation.baritone.api.command.Command
import meow.ancient.client.navigation.baritone.api.command.argument.IArgConsumer
import meow.ancient.client.navigation.baritone.api.command.datatypes.ForAxis
import meow.ancient.client.navigation.baritone.api.command.datatypes.ForBlockOptionalMeta
import meow.ancient.client.navigation.baritone.api.command.datatypes.ForDirection
import meow.ancient.client.navigation.baritone.api.command.datatypes.RelativeBlockPos
import meow.ancient.client.navigation.baritone.api.command.exception.CommandException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidStateException
import meow.ancient.client.navigation.baritone.api.command.exception.CommandInvalidTypeException
import meow.ancient.client.navigation.baritone.api.command.helpers.TabCompleteHelper
import meow.ancient.client.navigation.baritone.api.event.events.RenderEvent
import meow.ancient.client.navigation.baritone.api.event.listener.AbstractGameEventListener
import meow.ancient.client.navigation.baritone.api.schematic.*
import meow.ancient.client.navigation.baritone.api.schematic.mask.shape.CylinderMask
import meow.ancient.client.navigation.baritone.api.schematic.mask.shape.SphereMask
import meow.ancient.client.navigation.baritone.api.selection.ISelection
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMeta
import meow.ancient.client.navigation.baritone.api.utils.BlockOptionalMetaLookup
import meow.ancient.client.navigation.baritone.utils.BlockStateInterface
import meow.ancient.client.navigation.baritone.utils.IRenderer
import meow.ancient.client.navigation.baritone.utils.schematic.StaticSchematic
import net.minecraft.core.Direction
import net.minecraft.core.Vec3i
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import java.util.HashSet
import java.util.function.Function
import java.util.function.UnaryOperator
import java.util.stream.Stream

open class SelCommand(baritone: IBaritone) : Command(baritone, "sel", "selection", "s") {
    private var manager = baritone.getSelectionManager()
    private var pos1: BetterBlockPos? = null
    private var clipboard: ISchematic? = null
    private var clipboardOffset: Vec3i? = null

    init {
        baritone.getGameEventHandler().registerEventListener(object : AbstractGameEventListener {
            override fun onRenderPass(event: RenderEvent) {
                val corner = pos1
                if (!Baritone.settings().renderSelectionCorners.value || corner == null) {
                    return
                }
                val color = Baritone.settings().colorSelectionPos1.value
                val opacity = Baritone.settings().selectionOpacity.value
                val lineWidth = Baritone.settings().selectionLineWidth.value
                val ignoreDepth = Baritone.settings().renderSelectionIgnoreDepth.value
                IRenderer.box(AABB(corner), GizmoStyle.stroke(IRenderer.argb(color, opacity), lineWidth), ignoreDepth)
            }
        })
    }

    @Throws(CommandException::class)
    override fun execute(label: String, args: IArgConsumer) {
        val action = Action.getByName(args.getString())
            ?: throw CommandInvalidTypeException(args.consumed(), "an action")
        if (action == Action.POS1 || action == Action.POS2) {
            if (action == Action.POS2 && pos1 == null) {
                throw CommandInvalidStateException("Set pos1 first before using pos2")
            }
            val playerPos = ctx.viewerPos()
            val pos = if (args.hasAny()) args.getDatatypePost(RelativeBlockPos.INSTANCE, playerPos) else playerPos
            args.requireMax(0)
            if (action == Action.POS1) {
                pos1 = pos
                logDirect("Position 1 has been set")
            } else {
                manager.addSelection(pos1!!, pos)
                pos1 = null
                logDirect("Selection added")
            }
        } else if (action == Action.CLEAR) {
            args.requireMax(0)
            pos1 = null
            logDirect(String.format("Removed %d selections", manager.removeAllSelections().size))
        } else if (action == Action.UNDO) {
            args.requireMax(0)
            if (pos1 != null) {
                pos1 = null
                logDirect("Undid pos1")
            } else {
                val selections = manager.getSelections()
                if (selections.isEmpty()) {
                    throw CommandInvalidStateException("Nothing to undo!")
                } else {
                    pos1 = manager.removeSelection(selections[selections.size - 1])!!.pos1()
                    logDirect("Undid pos2")
                }
            }
        } else if (action.isFillAction()) {
            var type = if (action == Action.CLEARAREA) BlockOptionalMeta(Blocks.AIR)
                else args.getDatatypeFor(ForBlockOptionalMeta.INSTANCE)
            val replaces: BlockOptionalMetaLookup?
            val alignment: Direction.Axis?
            if (action == Action.REPLACE) {
                args.requireMin(1)
                val replacesList = ArrayList<BlockOptionalMeta>()
                replacesList.add(type)
                while (args.has(2)) {
                    replacesList.add(args.getDatatypeFor(ForBlockOptionalMeta.INSTANCE))
                }
                type = args.getDatatypeFor(ForBlockOptionalMeta.INSTANCE)
                replaces = BlockOptionalMetaLookup(*replacesList.toTypedArray())
                alignment = null
            } else if (action == Action.CYLINDER || action == Action.HCYLINDER) {
                args.requireMax(1)
                alignment = if (args.hasAny()) args.getDatatypeFor(ForAxis.INSTANCE) else Direction.Axis.Y
                replaces = null
            } else {
                args.requireMax(0)
                replaces = null
                alignment = null
            }
            val selections = manager.getSelections()
            if (selections.isEmpty()) {
                throw CommandInvalidStateException("No selections")
            }
            var origin = selections[0].min()
            val composite = CompositeSchematic(0, 0, 0)
            for (selection in selections) {
                val min = selection.min()
                origin = BetterBlockPos(
                    Math.min(origin.x, min.x),
                    Math.min(origin.y, min.y),
                    Math.min(origin.z, min.z)
                )
            }
            for (selection in selections) {
                val size = selection.size()
                val min = selection.min()
                val create = UnaryOperator<ISchematic> { fill ->
                    val w = fill.widthX()
                    val h = fill.heightY()
                    val l = fill.lengthZ()
                    when (action) {
                        Action.WALLS -> WallsSchematic(fill)
                        Action.SHELL -> ShellSchematic(fill)
                        Action.REPLACE -> ReplaceSchematic(fill, replaces!!)
                        Action.SPHERE -> MaskSchematic.create(fill, SphereMask(w, h, l, true).compute())
                        Action.HSPHERE -> MaskSchematic.create(fill, SphereMask(w, h, l, false).compute())
                        Action.CYLINDER -> MaskSchematic.create(fill, CylinderMask(w, h, l, true, alignment!!).compute())
                        Action.HCYLINDER -> MaskSchematic.create(fill, CylinderMask(w, h, l, false, alignment!!).compute())
                        else -> fill
                    }
                }
                val schematic = create.apply(FillSchematic(size.x, size.y, size.z, type))
                composite.put(schematic, min.x - origin.x, min.y - origin.y, min.z - origin.z)
            }
            baritone.getBuilderProcess().build("Fill", composite, origin)
            logDirect("Filling now")
        } else if (action == Action.COPY) {
            val playerPos = ctx.viewerPos()
            val pos = if (args.hasAny()) args.getDatatypePost(RelativeBlockPos.INSTANCE, playerPos) else playerPos
            args.requireMax(0)
            val selections = manager.getSelections()
            if (selections.isEmpty()) {
                throw CommandInvalidStateException("No selections")
            }
            val bsi = BlockStateInterface(ctx)
            var origin = selections[0].min()
            val composite = CompositeSchematic(0, 0, 0)
            for (selection in selections) {
                val min = selection.min()
                origin = BetterBlockPos(
                    Math.min(origin.x, min.x),
                    Math.min(origin.y, min.y),
                    Math.min(origin.z, min.z)
                )
            }
            for (selection in selections) {
                val size = selection.size()
                val min = selection.min()
                val blockstates = Array(size.x) { Array(size.z) { arrayOfNulls<BlockState>(size.y) } }
                for (x in 0 until size.x) {
                    for (y in 0 until size.y) {
                        for (z in 0 until size.z) {
                            blockstates[x][z][y] = bsi.get0(min.x + x, min.y + y, min.z + z)
                        }
                    }
                }
                @Suppress("UNCHECKED_CAST")
                val schematic: ISchematic = StaticSchematic(blockstates as Array<Array<Array<BlockState>>>)
                composite.put(schematic, min.x - origin.x, min.y - origin.y, min.z - origin.z)
            }
            clipboard = composite
            clipboardOffset = origin.subtract(pos)
            logDirect("Selection copied")
        } else if (action == Action.PASTE) {
            val playerPos = ctx.viewerPos()
            val pos = if (args.hasAny()) args.getDatatypePost(RelativeBlockPos.INSTANCE, playerPos) else playerPos
            args.requireMax(0)
            val copied = clipboard ?: throw CommandInvalidStateException("You need to copy a selection first")
            baritone.getBuilderProcess().build("Paste", copied, pos.offset(clipboardOffset!!))
            logDirect("Building now")
        } else if (action == Action.EXPAND || action == Action.CONTRACT || action == Action.SHIFT) {
            args.requireExactly(3)
            val transformTarget = TransformTarget.getByName(args.getString())
                ?: throw CommandInvalidStateException("Invalid transform type")
            val direction = args.getDatatypeFor(ForDirection.INSTANCE)
            val blocks = args.getAs(Int::class.javaObjectType)
            var selections = manager.getSelections()
            if (selections.isEmpty()) {
                throw CommandInvalidStateException("No selections found")
            }
            selections = transformTarget.transform(selections)
            for (selection in selections) {
                if (action == Action.EXPAND) {
                    manager.expand(selection, direction, blocks)
                } else if (action == Action.CONTRACT) {
                    manager.contract(selection, direction, blocks)
                } else {
                    manager.shift(selection, direction, blocks)
                }
            }
            logDirect(String.format("Transformed %d selections", selections.size))
        }
    }

    @Throws(CommandException::class)
    override fun tabComplete(label: String, args: IArgConsumer): Stream<String> {
        if (args.hasExactlyOne()) {
            return TabCompleteHelper()
                .append(*Action.getAllNames())
                .filterPrefix(args.getString())
                .sortAlphabetically()
                .stream()
        } else {
            val action = Action.getByName(args.getString())
            if (action != null) {
                if (action == Action.POS1 || action == Action.POS2) {
                    if (args.hasAtMost(3)) {
                        return args.tabCompleteDatatype(RelativeBlockPos.INSTANCE)
                    }
                } else if (action.isFillAction()) {
                    if (args.hasExactlyOne() || action == Action.REPLACE) {
                        while (args.has(2)) {
                            args.get()
                        }
                        return args.tabCompleteDatatype(ForBlockOptionalMeta.INSTANCE)
                    } else if (args.hasExactly(2) && (action == Action.CYLINDER || action == Action.HCYLINDER)) {
                        args.get()
                        return args.tabCompleteDatatype(ForAxis.INSTANCE)
                    }
                } else if (action == Action.EXPAND || action == Action.CONTRACT || action == Action.SHIFT) {
                    if (args.hasExactlyOne()) {
                        return TabCompleteHelper()
                            .append(*TransformTarget.getAllNames())
                            .filterPrefix(args.getString())
                            .sortAlphabetically()
                            .stream()
                    } else {
                        val target = TransformTarget.getByName(args.getString())
                        if (target != null && args.hasExactlyOne()) {
                            return args.tabCompleteDatatype(ForDirection.INSTANCE)
                        }
                    }
                }
            }
        }
        return Stream.empty()
    }

    override fun getShortDesc(): String = "WorldEdit-like commands"

    override fun getLongDesc(): List<String> = listOf(
        "The sel command allows you to manipulate Baritone's selections, similarly to WorldEdit.",
        "",
        "Using these selections, you can clear areas, fill them with blocks, or something else.",
        "",
        "The expand/contract/shift commands use a kind of selector to choose which selections to target. Supported ones are a/all, n/newest, and o/oldest.",
        "",
        "Usage:",
        "> sel pos1/p1/1 - Set position 1 to your current position.",
        "> sel pos1/p1/1 <x> <y> <z> - Set position 1 to a relative position.",
        "> sel pos2/p2/2 - Set position 2 to your current position.",
        "> sel pos2/p2/2 <x> <y> <z> - Set position 2 to a relative position.",
        "",
        "> sel clear/c - Clear the selection.",
        "> sel undo/u - Undo the last action (setting positions, creating selections, etc.)",
        "> sel set/fill/s/f [block] - Completely fill all selections with a block.",
        "> sel walls/w [block] - Fill in the walls of the selection with a specified block.",
        "> sel shell/shl [block] - The same as walls, but fills in a ceiling and floor too.",
        "> sel sphere/sph [block] - Fills the selection with a sphere bounded by the sides.",
        "> sel hsphere/hsph [block] - The same as sphere, but hollow.",
        "> sel cylinder/cyl [block] <axis> - Fills the selection with a cylinder bounded by the sides, oriented about the given axis. (default=y)",
        "> sel hcylinder/hcyl [block] <axis> - The same as cylinder, but hollow.",
        "> sel cleararea/ca - Basically 'set air'.",
        "> sel replace/r <blocks...> <with> - Replaces blocks with another block.",
        "> sel copy/cp <x> <y> <z> - Copy the selected area relative to the specified or your position.",
        "> sel paste/p <x> <y> <z> - Build the copied area relative to the specified or your position.",
        "",
        "> sel expand <target> <direction> <blocks> - Expand the targets.",
        "> sel contract <target> <direction> <blocks> - Contract the targets.",
        "> sel shift <target> <direction> <blocks> - Shift the targets (does not resize)."
    )

    internal enum class Action(vararg names: String) {
        POS1("pos1", "p1", "1"),
        POS2("pos2", "p2", "2"),
        CLEAR("clear", "c"),
        UNDO("undo", "u"),
        SET("set", "fill", "s", "f"),
        WALLS("walls", "w"),
        SHELL("shell", "shl"),
        SPHERE("sphere", "sph"),
        HSPHERE("hsphere", "hsph"),
        CYLINDER("cylinder", "cyl"),
        HCYLINDER("hcylinder", "hcyl"),
        CLEARAREA("cleararea", "ca"),
        REPLACE("replace", "r"),
        EXPAND("expand", "ex"),
        COPY("copy", "cp"),
        PASTE("paste", "p"),
        CONTRACT("contract", "ct"),
        SHIFT("shift", "sh");

        private val names = names

        fun isFillAction(): Boolean = this == SET || this == WALLS || this == SHELL ||
            this == SPHERE || this == HSPHERE || this == CYLINDER || this == HCYLINDER ||
            this == CLEARAREA || this == REPLACE

        companion object {
            @JvmStatic
            fun getByName(name: String): Action? {
                for (action in values()) {
                    for (alias in action.names) {
                        if (alias.equals(name, ignoreCase = true)) return action
                    }
                }
                return null
            }

            @JvmStatic
            fun getAllNames(): Array<String> {
                val names = HashSet<String>()
                for (action in values()) names.addAll(action.names)
                return names.toTypedArray()
            }
        }
    }

    internal enum class TransformTarget(private val transform: Function<Array<ISelection>, Array<ISelection>>, vararg names: String) {
        ALL(Function { it }, "all", "a"),
        NEWEST(Function { arrayOf(it[it.size - 1]) }, "newest", "n"),
        OLDEST(Function { arrayOf(it[0]) }, "oldest", "o");

        private val names = names

        fun transform(selections: Array<ISelection>): Array<ISelection> = transform.apply(selections)

        companion object {
            @JvmStatic
            fun getByName(name: String): TransformTarget? {
                for (target in values()) {
                    for (alias in target.names) {
                        if (alias.equals(name, ignoreCase = true)) return target
                    }
                }
                return null
            }

            @JvmStatic
            fun getAllNames(): Array<String> {
                val names = HashSet<String>()
                for (target in values()) names.addAll(target.names)
                return names.toTypedArray()
            }
        }
    }
}
