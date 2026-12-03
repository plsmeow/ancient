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

package meow.ancient.client.navigation.baritone.api.event.events

import meow.ancient.client.navigation.baritone.api.utils.Rotation

class RotationMoveEvent(private val type: Type, private var yaw: Float, private var pitch: Float) {
    private val original = Rotation(yaw, pitch)
    fun getOriginal(): Rotation = original
    fun setYaw(yaw: Float) { this.yaw = yaw }
    fun getYaw(): Float = yaw
    fun setPitch(pitch: Float) { this.pitch = pitch }
    fun getPitch(): Float = pitch
    fun getType(): Type = type
    enum class Type { MOTION_UPDATE, JUMP }
}
