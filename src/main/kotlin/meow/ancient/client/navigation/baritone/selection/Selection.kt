package meow.ancient.client.navigation.baritone.selection

import meow.ancient.client.navigation.baritone.api.selection.ISelection
import meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Vec3i
import net.minecraft.world.phys.AABB

open class Selection(private val pos1: BetterBlockPos, private val pos2: BetterBlockPos) : ISelection {
    private val min = BetterBlockPos(
        Math.min(pos1.x, pos2.x),
        Math.min(pos1.y, pos2.y),
        Math.min(pos1.z, pos2.z)
    )
    private val max = BetterBlockPos(
        Math.max(pos1.x, pos2.x),
        Math.max(pos1.y, pos2.y),
        Math.max(pos1.z, pos2.z)
    )
    private val size = Vec3i(max.x - min.x + 1, max.y - min.y + 1, max.z - min.z + 1)
    private val aabb = AABB(min.x.toDouble(), min.y.toDouble(), min.z.toDouble(), (max.x + 1).toDouble(), (max.y + 1).toDouble(), (max.z + 1).toDouble())

    override fun pos1(): BetterBlockPos = pos1
    override fun pos2(): BetterBlockPos = pos2
    override fun min(): BetterBlockPos = min
    override fun max(): BetterBlockPos = max
    override fun size(): Vec3i = size
    override fun aabb(): AABB = aabb
    override fun hashCode(): Int = pos1.hashCode() xor pos2.hashCode()
    override fun toString(): String = String.format("Selection{pos1=%s,pos2=%s}", pos1, pos2)

    private fun isPos2(facing: Direction): Boolean {
        val negative = facing.axisDirection.step < 0
        return when (facing.axis) {
            Direction.Axis.X -> (pos2.x > pos1.x) xor negative
            Direction.Axis.Y -> (pos2.y > pos1.y) xor negative
            Direction.Axis.Z -> (pos2.z > pos1.z) xor negative
            else -> throw IllegalStateException("Bad Direction.Axis")
        }
    }

    override fun expand(direction: Direction, blocks: Int): ISelection {
        return if (isPos2(direction)) {
            Selection(pos1, pos2.relative(direction, blocks))
        } else {
            Selection(pos1.relative(direction, blocks), pos2)
        }
    }

    override fun contract(direction: Direction, blocks: Int): ISelection {
        return if (isPos2(direction)) {
            Selection(pos1.relative(direction, blocks), pos2)
        } else {
            Selection(pos1, pos2.relative(direction, blocks))
        }
    }

    override fun shift(direction: Direction, blocks: Int): ISelection {
        return Selection(pos1.relative(direction, blocks), pos2.relative(direction, blocks))
    }
}
