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

package meow.ancient.client.navigation.baritone.pathing.movement

import meow.ancient.client.navigation.baritone.api.utils.input.Input
import net.minecraft.util.Mth
import java.util.stream.Stream

class MovementOption(private val input1: Input?, private val input2: Input?, private val motionX: Float, private val motionZ: Float) {
    constructor(input1: Input?, motionX: Float, motionZ: Float) : this(input1, null, motionX, motionZ)
    fun input1(): Input? = input1
    fun input2(): Input? = input2
    fun motionX(): Float = motionX
    fun motionZ(): Float = motionZ
    fun setInputs(movementState: MovementState) {
        if (input1 != null) movementState.setInput(input1, true)
        if (input2 != null) movementState.setInput(input2, true)
    }
    fun distanceToSq(otherX: Float, otherZ: Float): Float = Mth.abs(motionX() - otherX) + Mth.abs(motionZ() - otherZ)
    override fun equals(other: Any?): Boolean = other === this || other is MovementOption && input1 === other.input1 && input2 === other.input2 && java.lang.Float.compare(motionX, other.motionX) == 0 && java.lang.Float.compare(motionZ, other.motionZ) == 0
    override fun hashCode(): Int {
        var hash = input1?.hashCode() ?: 0
        hash = 31 * hash + (input2?.hashCode() ?: 0)
        hash = 31 * hash + java.lang.Float.hashCode(motionX)
        return 31 * hash + java.lang.Float.hashCode(motionZ)
    }
    override fun toString(): String = "MovementOption[input1=$input1, input2=$input2, motionX=$motionX, motionZ=$motionZ]"
    companion object {
        private const val SPRINT_MULTIPLIER = 1.3f
        @JvmStatic fun getOptions(motionX: Float, motionZ: Float, canSprint: Boolean): Stream<MovementOption> = Stream.of(
            MovementOption(Input.MOVE_FORWARD, if (canSprint) motionX * SPRINT_MULTIPLIER else motionX, if (canSprint) motionZ * SPRINT_MULTIPLIER else motionZ),
            MovementOption(Input.MOVE_BACK, -motionX, -motionZ),
            MovementOption(Input.MOVE_LEFT, -motionZ, motionX),
            MovementOption(Input.MOVE_RIGHT, motionZ, -motionX),
            MovementOption(Input.MOVE_FORWARD, Input.MOVE_LEFT, (if (canSprint) motionX * SPRINT_MULTIPLIER else motionX) - motionZ, (if (canSprint) motionZ * SPRINT_MULTIPLIER else motionZ) + motionX),
            MovementOption(Input.MOVE_FORWARD, Input.MOVE_RIGHT, (if (canSprint) motionX * SPRINT_MULTIPLIER else motionX) + motionZ, (if (canSprint) motionZ * SPRINT_MULTIPLIER else motionZ) - motionX),
            MovementOption(Input.MOVE_BACK, Input.MOVE_LEFT, -motionX - motionZ, -motionZ + motionX),
            MovementOption(Input.MOVE_BACK, Input.MOVE_RIGHT, -motionX + motionZ, -motionZ - motionX)
        )
    }
}
