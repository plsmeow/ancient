package meow.ancient.module.modules.combat.hitaura

import meow.ancient.client.util.rotation.RotationUtil
import meow.ancient.module.modules.combat.HitAuraModule.AimPointMode
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.random.Random

internal object AuraAimGeometry {
    fun point(eyes: Vec3, box: AABB, mode: AimPointMode): Vec3 = when (mode) {
        AimPointMode.NEAREST -> RotationUtil.getNearestPoint(eyes, box, 0.10)
        AimPointMode.MULTIPOINT, AimPointMode.LAZY -> RotationUtil.getMultipoint(eyes, box, 0.78)
        AimPointMode.HEAD -> Vec3(box.center.x,
            (box.minY + (box.maxY - box.minY) * 0.88).coerceAtMost(box.maxY - 0.05), box.center.z)
        AimPointMode.CHEST -> Vec3(box.center.x, box.minY + (box.maxY - box.minY) * 0.55, box.center.z)
    }

    fun insideLazyDeadZone(box: AABB, eyes: Vec3, anchorDirection: Vec3): Boolean {
        val core = AABB.ofSize(box.center, box.xsize * 0.4, box.ysize * 0.4, box.zsize * 0.4)
        val reach = eyes.distanceTo(box.center) + 1.0
        return core.contains(eyes) || core.clip(eyes, eyes.add(anchorDirection.scale(reach))).isPresent
    }

    fun randomOffset(): Vec3 = Vec3(
        Random.nextDouble(0.15, 0.85), Random.nextDouble(0.15, 0.85), Random.nextDouble(0.15, 0.85)
    )

    fun pointAt(box: AABB, offset: Vec3): Vec3 = Vec3(
        box.minX + box.xsize * offset.x,
        box.minY + box.ysize * offset.y,
        box.minZ + box.zsize * offset.z
    )
}
