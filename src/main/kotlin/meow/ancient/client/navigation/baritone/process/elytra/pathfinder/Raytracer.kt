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

package meow.ancient.client.navigation.baritone.process.elytra.pathfinder

import net.minecraft.core.BlockPos
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import java.util.ArrayList

class Raytracer private constructor() {
    private class Step {
        @JvmField var exitPlane = 0
        @JvmField var hitLen = 0.0
    }
    companion object {
        const val MISS = 0
        const val FINISHED = 1
        const val HIT = 2
        const val PLANE_YZ = 0
        const val PLANE_XZ = 1
        const val PLANE_XY = 2
        private val CHILD_BYTES = intArrayOf(0, 0, 1, 8, 64)
        @JvmStatic private fun reflect(x: Double, target: Double): Double = target - (x - target)
        @JvmStatic private fun max(x: Double, y: Double): Double {
            if (y.isNaN()) return x
            return if (x > y) x else y
        }
        @JvmStatic private fun min(x: Double, y: Double): Double {
            if (y.isNaN()) return x
            return if (x < y) x else y
        }
        @JvmStatic private fun exitPlane(tx1: Double, ty1: Double, tz1: Double): Int {
            if (tx1 < ty1) {
                if (tx1 < tz1) return PLANE_YZ
            } else {
                if (ty1 < tz1) return PLANE_XZ
            }
            return PLANE_XY
        }
        @JvmStatic private fun firstNode(tx0: Double, ty0: Double, tz0: Double, txm: Double, tym: Double, tzm: Double): Int {
            var answer = 0
            if (tx0 > ty0) {
                if (tx0 > tz0) {
                    if (tym < tx0) answer = answer or 2
                    if (tzm < tx0) answer = answer or 1
                    return answer
                }
            } else {
                if (ty0 > tz0) {
                    if (txm < ty0) answer = answer or 4
                    if (tzm < ty0) answer = answer or 1
                    return answer
                }
            }
            if (txm < tz0) answer = answer or 4
            if (tym < tz0) answer = answer or 2
            return answer
        }
        @JvmStatic private fun newNode(txm: Double, x: Int, tym: Double, y: Int, tzm: Double, z: Int): Int {
            var out = z
            if (txm < tym) out = if (txm < tzm) x else out
            else out = if (tym < tzm) y else out
            return out
        }
        @JvmStatic private fun m(origin: Double, nodeMin: Int, nodeMax: Int, t0: Double, t1: Double): Double {
            if (t0 == Double.POSITIVE_INFINITY || t1 == Double.POSITIVE_INFINITY) {
                val center = (nodeMin + nodeMax) / 2
                return if (origin < center) Double.POSITIVE_INFINITY else Double.NEGATIVE_INFINITY
            }
            return 0.5 * (t0 + t1)
        }
        @JvmStatic private fun emptyNode(section: LongArray, filled: Int, off: Int, level: Int): Boolean = when (level) {
            4 -> filled == 0
            3 -> (filled and (1 shl (off ushr 6))) == 0
            2 -> section[off ushr 3] == 0L
            else -> Chunk.byteAt(section, off) == 0
        }
        @JvmStatic private fun procSubtree(a: Int, ox: Double, oy: Double, oz: Double, targetLen: Double, tx0: Double, ty0: Double, tz0: Double, tx1: Double, ty1: Double, tz1: Double, level: Int, nx: Int, ny: Int, nz: Int, section: LongArray?, filled: Int, off: Int, bit: Int): Double {
            if (tx1 < 0.0 || ty1 < 0.0 || tz1 < 0.0) return Double.NaN
            if (tx0 >= targetLen || ty0 >= targetLen || tz0 >= targetLen) return Double.POSITIVE_INFINITY
            if (level == 0) {
                if (((Chunk.byteAt(section!!, off) shr bit) and 1) == 0) return Double.NaN
                return if (tx0 > ty0 && tx0 > tz0) tx0 else if (ty0 > tz0) ty0 else tz0
            }
            if (section == null || emptyNode(section, filled, off, level)) return Double.NaN
            val w = 1 shl level
            val txm = m(ox, nx, nx + w, tx0, tx1)
            val tym = m(oy, ny, ny + w, ty0, ty1)
            val tzm = m(oz, nz, nz + w, tz0, tz1)
            val half = w shr 1
            val childLevel = level - 1
            val childBytes = CHILD_BYTES[level]
            var currNode = firstNode(tx0, ty0, tz0, txm, tym, tzm)
            do {
                val i = currNode xor a
                val cx = nx + if ((i and 4) != 0) half else 0
                val cy = ny + if ((i and 2) != 0) half else 0
                val cz = nz + if ((i and 1) != 0) half else 0
                val childOff = if (level == 1) off else off + i * childBytes
                val r: Double
                when (currNode) {
                    0 -> {
                        r = procSubtree(a, ox, oy, oz, targetLen, tx0, ty0, tz0, txm, tym, tzm, childLevel, cx, cy, cz, section, filled, childOff, i)
                        if (!r.isNaN()) return r
                        currNode = newNode(txm, 4, tym, 2, tzm, 1)
                    }
                    1 -> {
                        r = procSubtree(a, ox, oy, oz, targetLen, tx0, ty0, tzm, txm, tym, tz1, childLevel, cx, cy, cz, section, filled, childOff, i)
                        if (!r.isNaN()) return r
                        currNode = newNode(txm, 5, tym, 3, tz1, 8)
                    }
                    2 -> {
                        r = procSubtree(a, ox, oy, oz, targetLen, tx0, tym, tz0, txm, ty1, tzm, childLevel, cx, cy, cz, section, filled, childOff, i)
                        if (!r.isNaN()) return r
                        currNode = newNode(txm, 6, ty1, 8, tzm, 3)
                    }
                    3 -> {
                        r = procSubtree(a, ox, oy, oz, targetLen, tx0, tym, tzm, txm, ty1, tz1, childLevel, cx, cy, cz, section, filled, childOff, i)
                        if (!r.isNaN()) return r
                        currNode = newNode(txm, 7, ty1, 8, tz1, 8)
                    }
                    4 -> {
                        r = procSubtree(a, ox, oy, oz, targetLen, txm, ty0, tz0, tx1, tym, tzm, childLevel, cx, cy, cz, section, filled, childOff, i)
                        if (!r.isNaN()) return r
                        currNode = newNode(tx1, 8, tym, 6, tzm, 5)
                    }
                    5 -> {
                        r = procSubtree(a, ox, oy, oz, targetLen, txm, ty0, tzm, tx1, tym, tz1, childLevel, cx, cy, cz, section, filled, childOff, i)
                        if (!r.isNaN()) return r
                        currNode = newNode(tx1, 8, tym, 7, tz1, 8)
                    }
                    6 -> {
                        r = procSubtree(a, ox, oy, oz, targetLen, txm, tym, tz0, tx1, ty1, tzm, childLevel, cx, cy, cz, section, filled, childOff, i)
                        if (!r.isNaN()) return r
                        currNode = newNode(tx1, 8, ty1, 8, tzm, 7)
                    }
                    else -> {
                        r = procSubtree(a, ox, oy, oz, targetLen, txm, tym, tzm, tx1, ty1, tz1, childLevel, cx, cy, cz, section, filled, childOff, i)
                        if (!r.isNaN()) return r
                        return Double.NaN
                    }
                }
            } while (currNode < 8)
            return Double.NaN
        }
        @JvmStatic private fun raytrace16(a: Int, rox: Double, roy: Double, roz: Double, rdx: Double, rdy: Double, rdz: Double, targetLen: Double, nx: Int, ny: Int, nz: Int, section: LongArray?, filled: Int, step: Step): Int {
            val divx = 1 / rdx; val divy = 1 / rdy; val divz = 1 / rdz
            val tx0 = (nx - rox) * divx; val tx1 = (nx + 16 - rox) * divx
            val ty0 = (ny - roy) * divy; val ty1 = (ny + 16 - roy) * divy
            val tz0 = (nz - roz) * divz; val tz1 = (nz + 16 - roz) * divz
            val tmin = max(max(tx0, ty0), tz0)
            val tmax = min(min(tx1, ty1), tz1)
            if (tmin <= tmax) {
                val r = procSubtree(a, rox, roy, roz, targetLen, tx0, ty0, tz0, tx1, ty1, tz1, 4, nx, ny, nz, section, filled, 0, 0)
                if (r == Double.POSITIVE_INFINITY) return FINISHED
                if (!r.isNaN()) { step.hitLen = r; return HIT }
                step.exitPlane = exitPlane(tx1, ty1, tz1)
                return MISS
            }
            if (tmin >= targetLen) return FINISHED
            step.exitPlane = exitPlane(tx1, ty1, tz1)
            return MISS
        }
        @JvmStatic fun raytrace(ctx: NetherPathfinder, fx: Double, fy: Double, fz: Double, tx: Double, ty: Double, tz: Double, fakeChunkMode: NetherPathfinder.CacheMiss): Vec3? {
            val vx = tx - fx; val vy = ty - fy; val vz = tz - fz
            val targetLen = Math.sqrt(vx * vx + vy * vy + vz * vz)
            if (!(targetLen < Double.POSITIVE_INFINITY)) throw IllegalArgumentException("ray with a coordinate that is not a finite number: ($fx, $fy, $fz) to ($tx, $ty, $tz)")
            if (targetLen == 0.0) {
                val bx = Mth.floor(fx); val by = Mth.floor(fy); val bz = Mth.floor(fz)
                if (!PathFinder.isInBounds(ctx.effectiveHeight, by)) return null
                val chunk = ctx.getRealChunkFromCacheOrFakeChunkMaybeGen(bx shr 4, bz shr 4, fakeChunkMode)
                if (!chunk.isSolid(bx and 15, by, bz and 15)) return null
                return Vec3(fx, fy, fz)
            }
            val dx = vx / targetLen; val dy = vy / targetLen; val dz = vz / targetLen
            var a = 0
            if (dx < 0.0) a = a or 4
            if (dy < 0.0) a = a or 2
            if (dz < 0.0) a = a or 1
            var nx = Mth.floor(fx) and 15.inv()
            var ny = Mth.floor(fy) and 15.inv()
            var nz = Mth.floor(fz) and 15.inv()
            val step = Step()
            while (true) {
                if (Thread.currentThread().isInterrupted) throw java.util.concurrent.CancellationException()
                val chunk = if (PathFinder.isInBounds(ctx.effectiveHeight, ny)) {
                    ctx.getRealChunkFromCacheOrFakeChunkMaybeGen(nx shr 4, nz shr 4, fakeChunkMode)
                } else null
                val section = chunk?.section(ny)
                var rox = fx; var roy = fy; var roz = fz; var rdx = dx; var rdy = dy; var rdz = dz
                if ((a and 4) != 0) { rox = reflect(fx, (nx + 8).toDouble()); rdx = -dx }
                if ((a and 2) != 0) { roy = reflect(fy, (ny + 8).toDouble()); rdy = -dy }
                if ((a and 1) != 0) { roz = reflect(fz, (nz + 8).toDouble()); rdz = -dz }
                val result = raytrace16(a, rox, roy, roz, rdx, rdy, rdz, targetLen, nx, ny, nz, section, chunk?.filled(ny) ?: 0, step)
                if (result == FINISHED) return null
                if (result == HIT) {
                    if (step.hitLen < 0.0) return Vec3(fx, fy, fz)
                    return Vec3(fx + dx * step.hitLen, fy + dy * step.hitLen, fz + dz * step.hitLen)
                }
                when (step.exitPlane) {
                    PLANE_XY -> nz += if ((a and 1) != 0) -16 else 16
                    PLANE_XZ -> ny += if ((a and 2) != 0) -16 else 16
                    else -> nx += if ((a and 4) != 0) -16 else 16
                }
            }
        }
        @JvmStatic private fun lastVisibleNode(ctx: NetherPathfinder, path: List<BlockPos>, currentNode: Int): Int {
            if (currentNode == path.size - 1) return currentNode
            val fromBlock = path[currentNode]
            var lastVisible = currentNode + 1
            for (i in lastVisible + 1 until path.size) {
                val currentBlock = path[i]
                if (fromBlock == currentBlock) continue
                if (raytrace(ctx, fromBlock.getX().toDouble(), fromBlock.getY().toDouble(), fromBlock.getZ().toDouble(), currentBlock.getX().toDouble(), currentBlock.getY().toDouble(), currentBlock.getZ().toDouble(), NetherPathfinder.CacheMiss.GENERATE) != null) return lastVisible
                lastVisible = i
            }
            return lastVisible
        }
        @JvmStatic fun refine(ctx: NetherPathfinder, path: List<BlockPos>): MutableList<BlockPos> {
            val out = ArrayList<BlockPos>()
            var i = 0
            while (i < path.size) {
                out.add(path[i])
                if (i == path.size - 1) break
                i = lastVisibleNode(ctx, path, i)
            }
            return out
        }
    }
}
