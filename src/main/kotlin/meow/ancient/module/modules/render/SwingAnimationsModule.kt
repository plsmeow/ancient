package meow.ancient.module.modules.render

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import meow.ancient.client.extensions.RENDER
import meow.ancient.module.Module
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState
import net.minecraft.util.Mth
import kotlin.math.PI
import kotlin.math.sin

object SwingAnimationsModule : Module(
    name = "SwingAnimations",
    category = RENDER
) {
    private val mode by mode(
        "Мод",
        "None",
        listOf("None", "Smooth", "Self", "Self 2", "Down", "Forward", "Touch", "BlockHit", "Pander", "Curt")
    )
    private val power by number("Сила", 3.0, 0.0, 10.0, 1.0, 0, isVisible = {
        mode != "Pander" && mode != "BlockHit" && mode != "Forward" && mode != "Curt" && mode != "None"
    })
    val speed by number("Скорость", 7.0, 0.0, 10.0, 1.0, 0)
    private val angle by number("Угол", 90.0, 0.0, 360.0, 5.0, 0, isVisible = {
        mode == "Self" || mode == "Self 2"
    })

    @JvmStatic
    fun swingDuration(): Int = 25 - speed.toInt() * 2

    fun renderSwordAnimation(
        matrices: PoseStack,
        swingProgress: Float,
        armX: Int,
        handState: FirstPersonHandsAndItemsRenderState,
        mainHand: Boolean,
        partialTicks: Float
    ): Boolean {
        val animation = mode
        if (animation == "None") return false
        val yaw = if (armX > 0) Axis.YP else Axis.YN
        val roll = if (armX > 0) Axis.ZP else Axis.ZN
        val anim = sin(swingProgress * PI).toFloat()
        val sin2 = Mth.sin((Mth.sqrt(swingProgress) * PI.toFloat()).toDouble())
        when (animation) {
            "Smooth" -> {
                val swingPower = power.toFloat() * 10.0f
                val f = Mth.sin((swingProgress * swingProgress * PI.toFloat()).toDouble())
                matrices.rotateDegrees(yaw, 45.0f + f * (-swingPower / 4.0f))
                matrices.rotateDegrees(roll, sin2 * -(swingPower / 4.0f))
                matrices.rotateDegrees(Axis.XP, sin2 * -swingPower)
                matrices.rotateDegrees(yaw, -45.0f)
            }

            "Self", "Self 2" -> {
                matrices.rotateDegrees(yaw, 90.0f)
                matrices.rotateDegrees(roll, if (animation == "Self") -60.0f else -30.0f)
                matrices.rotateDegrees(Axis.XP, -angle.toFloat() - (power.toFloat() * 10) * anim)
            }

            "Forward" -> {
                matrices.translate(0.0, 0.0, -0.3 * sin2)
                matrices.rotateDegrees(Axis.XP, sin2 * -35)
                matrices.rotateDegrees(roll, sin2 * 35)
            }

            "Down" -> {
                matrices.translate(armX * 0.56f, -0.52f - (anim * power.toFloat() / 24), -0.72f)
                matrices.rotateDegrees(yaw, 90.0f)
                matrices.rotateDegrees(roll, -30.0f)
                matrices.rotateDegrees(Axis.XP, -90.0f)
            }

            "Touch" -> {
                matrices.scale(1f, 1f, 1 + anim * power.toFloat() / 4)
                matrices.translate(0.0, 0.0, -0.265)
                matrices.rotateDegrees(Axis.XP, -100.0f)
            }

            "Curt" -> {
                val sinExtra = Mth.sin((swingProgress * PI.toFloat()).toDouble())
                matrices.translate(armX * (0.4f - sin2 * 0.2f), -0.2f + sin2 * 0.3f, -0.5f - sinExtra * 0.2f)
                matrices.rotateDegrees(yaw, 91.0f)
                matrices.rotateDegrees(roll, -40 + sin2 * -100)
                matrices.rotateDegrees(Axis.XP, -60.0f)
            }

            "Pander" -> {
                matrices.scale(0.8f, 0.8f, 0.8f)
                val oldHeight = if (mainHand) handState.oldMainHandHeight else handState.oldOffHandHeight
                val height = if (mainHand) handState.mainHandHeight else handState.offHandHeight
                val equip = 1.0f - Mth.lerp(partialTicks, oldHeight, height)
                matrices.translate(armX * (0.3f - anim * 0.15f), 0.2f - equip * 0.12f, -0.15f - anim * 0.13f)
                matrices.rotateDegrees(yaw, 76 - (10 * anim))
                matrices.rotateDegrees(roll, -16 - (8 * anim))
                matrices.rotateDegrees(Axis.XP, -83 - (26 * anim))
            }

            "BlockHit" -> {
                val f = Mth.sin((swingProgress * swingProgress * PI.toFloat()).toDouble())
                matrices.rotateDegrees(yaw, 45.0f)
                matrices.rotateDegrees(Axis.XP, f * -20.0f)
                matrices.rotateDegrees(roll, sin2 * -20.0f)
                matrices.rotateDegrees(Axis.XP, sin2 * -80.0f)
                matrices.translate(armX * -0.1f, 0.28f, 0.2f)
                matrices.rotateDegrees(yaw, 20.0f)
                matrices.rotateDegrees(Axis.XP, -80.0f)
                matrices.rotateDegrees(yaw, 20.0f)
            }
            else -> return false
        }
        return true
    }
}
