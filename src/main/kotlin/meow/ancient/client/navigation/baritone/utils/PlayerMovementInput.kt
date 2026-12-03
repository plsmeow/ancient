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

package meow.ancient.client.navigation.baritone.utils

import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.BaritoneIntegration
import meow.ancient.client.util.rotation.MoveFixMode
import meow.ancient.client.util.rotation.MoveFixProcessor
import meow.ancient.client.util.rotation.RotationManager
import net.minecraft.client.player.ClientInput
import net.minecraft.world.phys.Vec2

open class PlayerMovementInput internal constructor(private val handler: InputOverrideHandler) : ClientInput() {
    override fun tick() {
        var leftImpulse = 0.0f
        var forwardImpulse = 0.0f
        val jumping = handler.isInputForcedDown(Input.JUMP)
        val up = handler.isInputForcedDown(Input.MOVE_FORWARD)
        if (up) forwardImpulse++
        val down = handler.isInputForcedDown(Input.MOVE_BACK)
        if (down) forwardImpulse--
        val left = handler.isInputForcedDown(Input.MOVE_LEFT)
        if (left) leftImpulse++
        val right = handler.isInputForcedDown(Input.MOVE_RIGHT)
        if (right) leftImpulse--
        val sneaking = handler.isInputForcedDown(Input.SNEAK)
        val sprinting = handler.isInputForcedDown(Input.SPRINT)
        moveVector = Vec2(leftImpulse, forwardImpulse)
        keyPresses = net.minecraft.world.entity.player.Input(up, down, left, right, jumping, sneaking, sprinting)
        val baritone = handler.getBaritone()
        if (!baritone.getLookBehavior().overridesMovementRotation()) {
            val desiredYaw = baritone.getLookBehavior().desiredYaw()
            if (desiredYaw != null) {
                val actualYaw = RotationManager.getMovementYaw(baritone.getPlayerContext().player().yRot)
                val mode = if (RotationManager.isActive() && RotationManager.activeMoveFix == MoveFixMode.FREE) MoveFixMode.FREE else MoveFixMode.SILENT
                MoveFixProcessor.applyMoveFix(this, mode, actualYaw, desiredYaw)
            }
        }
        BaritoneIntegration.afterInput(this, true)
    }
}
