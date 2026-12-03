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

import meow.ancient.client.navigation.baritone.Baritone
import meow.ancient.client.navigation.baritone.api.BaritoneAPI
import meow.ancient.client.navigation.baritone.api.event.events.TickEvent
import meow.ancient.client.navigation.baritone.api.utils.IInputOverrideHandler
import meow.ancient.client.navigation.baritone.api.utils.input.Input
import meow.ancient.client.navigation.baritone.behavior.Behavior
import net.minecraft.client.player.KeyboardInput

class InputOverrideHandler(baritone: Baritone) : Behavior(baritone), IInputOverrideHandler {
    private val inputForceStateMap = HashMap<Input?, Boolean>()
    private val blockBreakHelper = BlockBreakHelper(baritone.getPlayerContext())
    private val blockPlaceHelper = BlockPlaceHelper(baritone.getPlayerContext())
    override fun isInputForcedDown(input: Input?): Boolean = input != null && inputForceStateMap.getOrDefault(input, false)
    override fun setInputForceState(input: Input?, forced: Boolean) {
        inputForceStateMap[input] = forced
    }
    override fun clearAllKeys() {
        inputForceStateMap.clear()
    }
    override fun onTick(event: TickEvent) {
        if (event.getType() == TickEvent.Type.OUT) return
        if (isInputForcedDown(Input.CLICK_LEFT)) setInputForceState(Input.CLICK_RIGHT, false)
        if (inControl()) {
            if (ctx.player().input.javaClass != PlayerMovementInput::class.java) {
                ctx.player().input = PlayerMovementInput(this)
            }
        } else {
            if (ctx.player().input.javaClass == PlayerMovementInput::class.java) {
                ctx.player().input = KeyboardInput(ctx.minecraft().options)
            }
        }
    }
    internal fun applyActions(enabled: Boolean, movementEnabled: Boolean) {
        if (!enabled) blockBreakHelper.stopBreakingBlock()
        else blockBreakHelper.tick(isInputForcedDown(Input.CLICK_LEFT))
        blockPlaceHelper.tick(enabled && isInputForcedDown(Input.CLICK_RIGHT))
        if (!movementEnabled) clearAllKeys()
    }

    internal fun resetSession() {
        clearAllKeys()
        blockBreakHelper.stopBreakingBlock()
        if (ctx.minecraft().player?.input is PlayerMovementInput) {
            ctx.player().input = KeyboardInput(ctx.minecraft().options)
        }
    }
    internal fun inControl(): Boolean {
        if (baritone.getPathingControlManager().integrationPaused) return false
        for (input in arrayOf(Input.MOVE_FORWARD, Input.MOVE_BACK, Input.MOVE_LEFT, Input.MOVE_RIGHT, Input.SNEAK, Input.JUMP)) {
            if (isInputForcedDown(input)) return true
        }
        return baritone.getPathingBehavior().isPathing() || baritone !== BaritoneAPI.getProvider().getPrimaryBaritone()
    }
    fun getBlockBreakHelper(): BlockBreakHelper = blockBreakHelper
    internal fun getBaritone(): Baritone = baritone
}
