package meow.ancient.client.util.pathfinder.ground

import meow.ancient.client.util.pathfinder.NavigationControls
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.tags.BlockTags
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.LadderBlock

internal fun BlockGetter.climbable(pos: BlockPos) = getBlockState(pos).`is`(BlockTags.CLIMBABLE)

internal fun BlockGetter.protectedStep(pos: BlockPos): Boolean {
    val state = getBlockState(pos)
    if (state.`is`(BlockTags.CLIMBABLE) || state.`is`(BlockTags.STAIRS)) return true
    for (side in Direction.Plane.HORIZONTAL) {
        val neighbor = getBlockState(pos.relative(side))
        if (neighbor.block is LadderBlock && neighbor.getValue(LadderBlock.FACING) == side) return true
    }
    return false
}

internal fun NavigationControls.climb(level: BlockGetter, from: BlockPos, to: BlockPos) {
    if (to.y <= from.y) return
    val state = level.getBlockState(from)
    if (state.block is LadderBlock) {
        val wall = state.getValue(LadderBlock.FACING).opposite
        forward = turn(wall.toYRot(), -15f)
    }
    jump = true
}
