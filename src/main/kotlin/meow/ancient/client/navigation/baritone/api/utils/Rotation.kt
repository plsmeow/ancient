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

package meow.ancient.client.navigation.baritone.api.utils

open class Rotation(private val yaw: Float, private val pitch: Float) {
    init {
        if (yaw.isInfinite() || yaw.isNaN() || pitch.isInfinite() || pitch.isNaN()) {
            throw IllegalStateException("$yaw $pitch")
        }
    }

    open fun getYaw(): Float = yaw
    open fun getPitch(): Float = pitch
    open fun add(other: Rotation): Rotation = Rotation(yaw + other.yaw, pitch + other.pitch)
    open fun subtract(other: Rotation): Rotation = Rotation(yaw - other.yaw, pitch - other.pitch)
    open fun clamp(): Rotation = Rotation(yaw, clampPitch(pitch))
    open fun normalize(): Rotation = Rotation(normalizeYaw(yaw), pitch)
    open fun normalizeAndClamp(): Rotation = Rotation(normalizeYaw(yaw), clampPitch(pitch))
    open fun withPitch(pitch: Float): Rotation = Rotation(yaw, pitch)
    open fun isReallyCloseTo(other: Rotation): Boolean = yawIsReallyClose(other) && Math.abs(pitch - other.pitch) < 0.01
    open fun yawIsReallyClose(other: Rotation): Boolean {
        val yawDiff = Math.abs(normalizeYaw(yaw) - normalizeYaw(other.yaw))
        return yawDiff < 0.01 || yawDiff > 359.99
    }

    override fun toString(): String = "Yaw: $yaw, Pitch: $pitch"

    companion object {
        @JvmStatic fun clampPitch(pitch: Float): Float = Math.max(-90f, Math.min(90f, pitch))
        @JvmStatic fun normalizeYaw(yaw: Float): Float {
            var newYaw = yaw % 360f
            if (newYaw < -180f) newYaw += 360f
            if (newYaw > 180f) newYaw -= 360f
            return newYaw
        }
        @JvmStatic fun yawDistanceFromOffset(yaw: Float, offsetYaw: Float): Float {
            if (((yaw > 0f) xor (offsetYaw > 0f)) && ((yaw > 90f || yaw < -90f) xor (offsetYaw > 90f || offsetYaw < -90f))) {
                return if (yaw < 0f) 360f + (yaw - offsetYaw) else 360f - (yaw - offsetYaw)
            }
            return yaw - offsetYaw
        }
    }
}
