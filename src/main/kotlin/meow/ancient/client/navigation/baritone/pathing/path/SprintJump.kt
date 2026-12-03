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

package meow.ancient.client.navigation.baritone.pathing.path

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath
import meow.ancient.client.navigation.baritone.api.utils.IPlayerContext
import meow.ancient.client.navigation.baritone.api.utils.Rotation
import meow.ancient.client.navigation.baritone.pathing.movement.Movement
import meow.ancient.client.navigation.baritone.pathing.movement.MovementHelper
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementAscend
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementDescend
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementDiagonal
import meow.ancient.client.navigation.baritone.pathing.movement.movements.MovementTraverse
import net.minecraft.core.BlockPos
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import java.util.Arrays

internal class SprintJump(@JvmField val floors: DoubleArray, private val spacing: Double, private val groundAccel: Double) {
    private val halfWidth = 0.3 * spacing
    private var originX = 0.0
    private var originZ = 0.0
    private var takeoffY = 0.0
    private var ux = 0.0
    private var uz = 0.0
    private var target = 0.0
    private var apex = 0.0
    private var pushing = false
    @JvmField var ticks = 0

    data class Landing(private val s: Double, private val y: Double, private val apex: Double, private val v: Double, private val ticks: Int) {
        fun s(): Double = s
        fun y(): Double = y
        fun apex(): Double = apex
        fun v(): Double = v
        fun ticks(): Int = ticks
    }

    private fun along(vec: Vec3): Double = vec.x * ux + vec.z * uz
    private fun across(vec: Vec3): Double = vec.z * ux - vec.x * uz

    fun plan(s: Double, v: Double): Double? {
        val climb = stepUpAhead(0)
        val chained = if (climb) choose(s, v, MARGINS, true) else null
        return if (chained != null || climb && canHop(s, v, MARGINS, true, 1)) chained else choose(s, v, MARGINS, false)
    }

    private fun choose(s: Double, v: Double, margins: DoubleArray, chain: Boolean): Double? {
        if (works(s, v, margins, Double.NaN, chain)) return Double.NaN
        val full = jump(s, v, Double.NaN)
        var k = floors.size - 1
        while (k >= 1) {
            if ((full == null || k * spacing <= full.s() + spacing / 2) && works(s, v, margins, k * spacing, chain)) return k * spacing
            k--
        }
        return null
    }

    private fun works(s: Double, v: Double, margins: DoubleArray, target: Double, chain: Boolean): Boolean {
        for (margin in margins) {
            val landing = jump(s, v * margin, target)
            if (!safe(landing) || !target.isNaN() && landing!!.s() - s < (if (landing.y() < -EPS || chain) SLOW_PACE else FLAT_PACE) * landing.ticks()) return false
        }
        return !chain || chains(jump(s, v, target)!!)
    }

    private fun chains(landing: Landing): Boolean {
        val cell = Math.round(landing.s() / spacing).toInt()
        if (!stepUpAhead(cell)) return true
        val next = DoubleArray(floors.size - cell)
        Arrays.setAll(next) { floors[cell + it] - landing.y() }
        return SprintJump(next, spacing, groundAccel).canHop(landing.s() - cell * spacing, landing.v(), doubleArrayOf(1.0), false, 0)
    }

    private fun canHop(s0: Double, v0: Double, margins: DoubleArray, chain: Boolean, from: Int): Boolean {
        var s = s0
        var v = v0
        var wait = 0
        while (wait <= 2 && highest(s) <= EPS) {
            if (wait >= from && choose(s, v, margins, chain) != null) return true
            s += v + groundAccel
            v = (v + groundAccel) * GROUND_FRICTION
            wait++
        }
        return false
    }

    private fun stepUpAhead(cell: Int): Boolean {
        var k = cell + 1
        while (k < floors.size) {
            if (floors[k] > floors[cell] + EPS) return true
            k++
        }
        return false
    }

    fun jump(s: Double, v: Double, target: Double): Landing? = fly(s, v + JUMP_BOOST, 0.0, JUMP, 0.0, true, target)

    private fun fly(s0: Double, v0: Double, y0: Double, vy0: Double, apex0: Double, jumping: Boolean, target: Double): Landing? {
        var s = s0
        var v = v0
        var y = y0
        var vy = vy0
        var apex = apex0
        var committed = false
        for (tick in 0 until MAX_TICKS) {
            val jumpTick = jumping && tick == 0
            val throttle = if (jumpTick) 0 else if (target == BRAKE_THEN_PUSH) (if (tick == 0) -1 else 1) else throttle(s, v, y, vy, apex, target, committed)
            committed = throttle > 0
            val disp = v + if (jumpTick) groundAccel else AIR_ACCEL * throttle
            y += vy
            apex = Math.max(apex, y)
            val landed = vy < 0 && y <= highest(s) + EPS
            y = if (landed) highest(s) else y
            s += disp
            if (highest(s) > y + EPS) return null
            if (landed) return Landing(s, y, apex, disp * AIR_FRICTION, tick + 1)
            v = disp * if (jumpTick) GROUND_FRICTION else AIR_FRICTION
            vy = (vy - GRAVITY) * 0.98
        }
        return null
    }

    private fun throttle(s: Double, v: Double, y: Double, vy: Double, apex: Double, target: Double, committed: Boolean): Int {
        if (target.isNaN() || committed) return 1
        val late = fly(s, v, y, vy, apex, false, BRAKE_THEN_PUSH)
        return if (late == null || late.s() >= target) -1 else 1
    }

    fun safe(landing: Landing?): Boolean {
        if (landing == null || landing.apex() - landing.y() >= SAFE_FALL) return false
        val cell = Math.round(landing.s() / spacing).toInt()
        return cell >= 0 && cell < floors.size && Math.abs(floors[cell] - landing.y()) < EPS && highest(landing.s() + Math.max(0.0, landing.v()) / (1 - GROUND_FRICTION)) != Double.POSITIVE_INFINITY
    }

    private fun highest(s: Double): Double {
        var top = Double.NEGATIVE_INFINITY
        var k = Math.floor((s - halfWidth) / spacing - 0.5).toInt() + 1
        while (k <= Math.ceil((s + halfWidth) / spacing + 0.5) - 1) {
            if (k >= floors.size) return Double.POSITIVE_INFINITY
            top = Math.max(top, floors[Math.max(k, 0)])
            k++
        }
        return top
    }

    fun steer(ctx: IPlayerContext): Rotation {
        val pos = ctx.player().position().subtract(originX, 0.0, originZ)
        val vel = ctx.player().deltaMovement
        var throttle = 1
        var accel = JUMP_BOOST + groundAccel
        if (ticks++ > 0) {
            apex = Math.max(apex, pos.y - takeoffY)
            throttle = throttle(along(pos), along(vel), pos.y - takeoffY, vel.y, apex, target, pushing)
            pushing = throttle > 0
            accel = AIR_ACCEL
        }
        val side = Math.max(-0.5, Math.min(0.5, (-across(pos) * 0.3 - across(vel)) / accel))
        val forward = throttle * Math.sqrt(1 - side * side)
        val yaw = Math.toDegrees(Math.atan2(uz * forward + ux * side, ux * forward - uz * side)).toFloat() - 90
        return Rotation(yaw, ctx.playerRotations().getPitch())
    }

    companion object {
        const val GROUND_FRICTION: Double = 0.6 * 0.91
        const val AIR_FRICTION: Double = 0.91
        const val AIR_ACCEL: Double = 0.026 * 0.98
        const val JUMP_BOOST: Double = 0.2
        private const val JUMP = 0.42
        private const val GRAVITY = 0.08
        private const val SAFE_FALL = 3.0
        private const val EPS = 1e-6
        private const val FLAT_PACE = 0.28
        private const val SLOW_PACE = 0.15
        const val MAX_RUNWAY = 10
        const val MAX_TICKS = 40
        private val MARGINS = doubleArrayOf(0.85, 1.0, 1.15)
        private const val BRAKE_THEN_PUSH = Double.NEGATIVE_INFINITY

        @JvmStatic
        fun plan(ctx: IPlayerContext, path: IPath, pathPosition: Int): SprintJump? {
            val player = ctx.player()
            val start = path.positions()[pathPosition]
            val dir = path.movements()[pathPosition].getDirection()
            val diagonal = dir.x != 0 && dir.z != 0
            if (!player.onGround() || !player.isSprinting || player.isInWater || player.isInLava || player.onClimbable()
                || ctx.playerFeet() != start || Math.abs(player.y - start.y) > 1e-3
                || diagonal && !Baritone.settings().sprintJumpingDiagonals.value
                || player.hasEffect(MobEffects.JUMP_BOOST) || player.hasEffect(MobEffects.SLOW_FALLING) || player.hasEffect(MobEffects.LEVITATION)
                || Math.abs(player.getAttributeValue(Attributes.JUMP_STRENGTH) - JUMP) > EPS || player.getAttributeValue(Attributes.GRAVITY) != GRAVITY
                || player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) < SAFE_FALL
                || !solidFloor(ctx, start.below()) || !clear(ctx, start.x, start.y, start.z, start.y + 3)) return null
            val floors = DoubleArray(MAX_RUNWAY + 1)
            var n = 1
            var i = pathPosition
            while (i < path.movements().size && n <= MAX_RUNWAY) {
                val movement = path.movements()[i] as Movement
                val src = movement.getSrc()
                val dest = movement.getDest()
                val top = Math.max(dest.y + 2, start.y + 3)
                val walking = if (diagonal) movement is MovementDiagonal && dest.y == src.y else movement is MovementTraverse || movement is MovementAscend || movement is MovementDescend
                if (!walking || dest.x - src.x != dir.x || dest.z - src.z != dir.z
                    || movement.toBreakCached == null || movement.toBreakCached!!.isNotEmpty() || movement.toPlaceCached == null || movement.toPlaceCached!!.isNotEmpty()
                    || !solidFloor(ctx, dest.below()) || !clear(ctx, dest.x, dest.y, dest.z, top)
                    || diagonal && !(side(ctx, src.x + dir.x, src.y, src.z, top) && side(ctx, src.x, src.y, src.z + dir.z, top))) break
                floors[n] = (dest.y - start.y).toDouble()
                i++
                n++
            }
            val spacing = if (diagonal) Math.sqrt(2.0) else 1.0
            val jump = SprintJump(Arrays.copyOf(floors, n), spacing, player.speed * 0.98)
            jump.originX = start.x + 0.5
            jump.originZ = start.z + 0.5
            jump.takeoffY = start.y.toDouble()
            jump.ux = dir.x / spacing
            jump.uz = dir.z / spacing
            val pos = player.position().subtract(jump.originX, 0.0, jump.originZ)
            val vel = player.deltaMovement
            if (n < 3 || Math.abs(jump.across(pos)) > 0.2 || Math.abs(jump.across(vel)) > 0.08) return null
            val target = jump.plan(jump.along(pos), jump.along(vel)) ?: return null
            jump.target = target
            return jump
        }

        private fun solidFloor(ctx: IPlayerContext, pos: BlockPos): Boolean {
            val state = ctx.world().getBlockState(pos)
            return state.block.friction == 0.6f && state.block.speedFactor == 1.0f && state.block.jumpFactor == 1.0f && !state.`is`(Blocks.MAGMA_BLOCK) && state.isCollisionShapeFullBlock(ctx.world(), pos)
        }

        private fun side(ctx: IPlayerContext, x: Int, y: Int, z: Int, top: Int): Boolean = solidFloor(ctx, BlockPos(x, y - 1, z)) && clear(ctx, x, y, z, top)

        private fun clear(ctx: IPlayerContext, x: Int, y: Int, z: Int, top: Int): Boolean {
            for (yy in y..top) if (!MovementHelper.fullyPassable(ctx, BlockPos(x, yy, z))) return false
            return true
        }
    }
}
