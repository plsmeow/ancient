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

import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath
import java.util.Objects
import java.util.Optional

class PathCalculationResult {
    private val path: IPath?
    private val type: Type
    constructor(type: Type) : this(type, null)
    constructor(type: Type, path: IPath?) {
        Objects.requireNonNull(type)
        this.path = path
        this.type = type
    }
    fun getPath(): Optional<IPath> = Optional.ofNullable(path)
    fun getType(): Type = type
    enum class Type { SUCCESS_TO_GOAL, SUCCESS_SEGMENT, FAILURE, CANCELLATION, EXCEPTION }
}
