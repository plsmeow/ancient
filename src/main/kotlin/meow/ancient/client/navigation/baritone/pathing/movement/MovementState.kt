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

import meow.ancient.client.navigation.baritone.api.pathing.movement.MovementStatus
import meow.ancient.client.navigation.baritone.api.utils.Rotation
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import java.util.HashMap
import java.util.Optional

open class MovementState {
    private var status: MovementStatus? = null
    private var target = MovementTarget()
    private val inputState: MutableMap<Input, Boolean> = HashMap()

    open fun setStatus(status: MovementStatus): MovementState { this.status = status; return this }
    open fun getStatus(): MovementStatus? = status
    open fun getTarget(): MovementTarget = target
    open fun setTarget(target: MovementTarget): MovementState { this.target = target; return this }
    open fun setInput(input: Input, forced: Boolean): MovementState { inputState.put(input, forced); return this }
    open fun getInputStates(): MutableMap<Input, Boolean> = inputState

    open class MovementTarget(@JvmField var rotation: Rotation?, private var forceRotations: Boolean) {
        constructor() : this(null, false)
        fun getRotation(): Optional<Rotation> = Optional.ofNullable(rotation)
        open fun hasToForceRotations(): Boolean = forceRotations
    }
}
