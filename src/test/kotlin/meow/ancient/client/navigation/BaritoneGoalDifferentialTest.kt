package meow.ancient.client.navigation

import baritone.api.pathing.goals.Goal as JavaGoal
import baritone.api.pathing.goals.GoalAxis as JavaGoalAxis
import baritone.api.pathing.goals.GoalBlock as JavaGoalBlock
import baritone.api.pathing.goals.GoalComposite as JavaGoalComposite
import baritone.api.pathing.goals.GoalGetToBlock as JavaGoalGetToBlock
import baritone.api.pathing.goals.GoalInverted as JavaGoalInverted
import baritone.api.pathing.goals.GoalNear as JavaGoalNear
import baritone.api.pathing.goals.GoalRunAway as JavaGoalRunAway
import baritone.api.pathing.goals.GoalStrictDirection as JavaGoalStrictDirection
import baritone.api.pathing.goals.GoalTwoBlocks as JavaGoalTwoBlocks
import baritone.api.pathing.goals.GoalXZ as JavaGoalXZ
import baritone.api.pathing.goals.GoalYLevel as JavaGoalYLevel
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalAxis
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalBlock
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalComposite
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalGetToBlock
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalInverted
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalNear
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalRunAway
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalStrictDirection
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalTwoBlocks
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalXZ
import meow.ancient.client.navigation.baritone.api.pathing.goals.GoalYLevel
import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.Bootstrap
import net.minecraft.world.phys.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.After
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import java.util.Random

class BaritoneGoalDifferentialTest {
    private var settingsSaved = false
    private var originalCost = 0.0
    private var portCost = 0.0
    private var originalAxis = 0
    private var portAxis = 0

    @Before
    fun useMatchingDefaultGoalSettings() {
        val original = baritone.api.BaritoneAPI.getSettings()
        val port = meow.ancient.client.navigation.baritone.api.BaritoneAPI.getSettings()
        assertBits("costHeuristic default", original.costHeuristic.defaultValue, port.costHeuristic.defaultValue)
        assertEquals("axisHeight default", original.axisHeight.defaultValue, port.axisHeight.defaultValue)
        originalCost = original.costHeuristic.value
        portCost = port.costHeuristic.value
        originalAxis = original.axisHeight.value
        portAxis = port.axisHeight.value
        settingsSaved = true
        original.costHeuristic.value = original.costHeuristic.defaultValue
        port.costHeuristic.value = original.costHeuristic.defaultValue
        original.axisHeight.value = original.axisHeight.defaultValue
        port.axisHeight.value = original.axisHeight.defaultValue
    }

    @After
    fun restoreGoalSettings() {
        if (!settingsSaved) return
        val original = baritone.api.BaritoneAPI.getSettings()
        val port = meow.ancient.client.navigation.baritone.api.BaritoneAPI.getSettings()
        original.costHeuristic.value = originalCost
        port.costHeuristic.value = portCost
        original.axisHeight.value = originalAxis
        port.axisHeight.value = portAxis
    }

    private fun assertBits(message: String, expected: Double, actual: Double) {
        assertEquals(message, java.lang.Double.doubleToRawLongBits(expected), java.lang.Double.doubleToRawLongBits(actual))
    }

    private fun compareAt(original: JavaGoal, port: Goal, x: Int, y: Int, z: Int) {
        val location = "${original.javaClass.simpleName} at ($x,$y,$z)"
        assertEquals(location, original.isInGoal(x, y, z), port.isInGoal(x, y, z))
        assertBits(location, original.heuristic(x, y, z), port.heuristic(x, y, z))
        val pos = BlockPos(x, y, z)
        assertEquals("$location BlockPos", original.isInGoal(pos), port.isInGoal(pos))
        assertBits("$location BlockPos", original.heuristic(pos), port.heuristic(pos))
    }

    private fun compareCoordinates(original: JavaGoal, port: Goal, origin: BlockPos) {
        for (dx in intArrayOf(-3, -1, 0, 1, 3)) {
            for (dy in intArrayOf(-5, -2, -1, 0, 1, 2, 5)) {
                for (dz in intArrayOf(-3, -1, 0, 1, 3)) {
                    compareAt(original, port, origin.x + dx, origin.y + dy, origin.z + dz)
                }
            }
        }
        val random = Random(0x5bb372eff0cf0daL)
        repeat(48) {
            compareAt(original, port, random.nextInt(), random.nextInt(), random.nextInt())
        }
        for (coordinate in intArrayOf(Int.MIN_VALUE, Int.MIN_VALUE + 1, -46341, 46341, Int.MAX_VALUE - 1, Int.MAX_VALUE)) {
            compareAt(original, port, coordinate, coordinate, coordinate)
            compareAt(original, port, coordinate, 0, -coordinate)
        }
    }

    @Test
    fun coordinateGoalsPreserveMembershipVerticalOffsetsAndOverflow() {
        for (origin in arrayOf(BlockPos.ZERO, BlockPos(-17, -64, 31), BlockPos(27, 319, -43), BlockPos(Int.MIN_VALUE, Int.MAX_VALUE, -1))) {
            val pairs = arrayOf<Pair<JavaGoal, Goal>>(
                JavaGoalBlock(origin) to GoalBlock(origin),
                JavaGoalBlock(origin.x, origin.y, origin.z) to GoalBlock(origin.x, origin.y, origin.z),
                JavaGoalGetToBlock(origin) to GoalGetToBlock(origin),
                JavaGoalTwoBlocks(origin) to GoalTwoBlocks(origin),
                JavaGoalTwoBlocks(origin.x, origin.y, origin.z) to GoalTwoBlocks(origin.x, origin.y, origin.z),
                JavaGoalXZ(origin.x, origin.z) to GoalXZ(origin.x, origin.z),
                JavaGoalYLevel(origin.y) to GoalYLevel(origin.y)
            )
            for ((original, port) in pairs) {
                compareCoordinates(original, port, origin)
                assertBits(original.javaClass.simpleName, original.heuristic(), port.heuristic())
            }
            for (range in intArrayOf(-3, -1, 0, 1, 3, 46341, Int.MIN_VALUE, Int.MAX_VALUE)) {
                compareCoordinates(JavaGoalNear(origin, range), GoalNear(origin, range), origin)
            }
        }
        val originalPos = baritone.api.utils.BetterBlockPos(-37, -64, 59)
        val portPos = meow.ancient.client.navigation.baritone.api.utils.BetterBlockPos(-37, -64, 59)
        compareCoordinates(JavaGoalXZ(originalPos), GoalXZ(portPos), BlockPos(-37, -64, 59))
    }

    @Test
    fun nearGoalCompletionThresholdPreservesPrimitiveSetScan() {
        for (origin in arrayOf(BlockPos.ZERO, BlockPos(-5, -64, 7))) {
            for (range in intArrayOf(-3, -1, 0, 1, 2, 3)) {
                assertBits("GoalNear range $range", JavaGoalNear(origin, range).heuristic(), GoalNear(origin, range).heuristic())
            }
        }
    }

    @Test
    fun axisAndStrictDirectionPreserveAbsoluteValuesAndIntegerProducts() {
        compareCoordinates(JavaGoalAxis(), GoalAxis(), BlockPos(0, 120, 0))
        for (origin in arrayOf(BlockPos(-13, -64, 27), BlockPos(Int.MAX_VALUE, Int.MIN_VALUE, -1))) {
            for (direction in arrayOf(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST)) {
                val original = JavaGoalStrictDirection(origin, direction)
                val port = GoalStrictDirection(origin, direction)
                compareCoordinates(original, port, origin)
                assertBits("strict direction $direction", original.heuristic(), port.heuristic())
            }
        }
        for (direction in arrayOf(Direction.UP, Direction.DOWN)) {
            assertThrows(IllegalArgumentException::class.java) { JavaGoalStrictDirection(BlockPos.ZERO, direction) }
            assertThrows(IllegalArgumentException::class.java) { GoalStrictDirection(BlockPos.ZERO, direction) }
        }
    }

    @Test
    fun invertedAndCompositeGoalsPreserveEmptyOrderingAndInfinity() {
        val originalBlock = JavaGoalBlock(-4, -64, 9)
        val portBlock = GoalBlock(-4, -64, 9)
        val originalNear = JavaGoalNear(BlockPos(7, 12, -3), 2)
        val portNear = GoalNear(BlockPos(7, 12, -3), 2)
        val pairs = arrayOf<Pair<JavaGoal, Goal>>(
            JavaGoalInverted(originalBlock) to GoalInverted(portBlock),
            JavaGoalComposite() to GoalComposite(emptyArray()),
            JavaGoalComposite(originalBlock, originalNear) to GoalComposite(arrayOf<Goal>(portBlock, portNear)),
            JavaGoalComposite(originalNear, originalBlock, JavaGoalInverted(originalBlock)) to
                GoalComposite(arrayOf(portNear, portBlock, GoalInverted(portBlock)))
        )
        for ((original, port) in pairs) {
            compareCoordinates(original, port, BlockPos(-4, -64, 9))
            assertBits(original.javaClass.simpleName, original.heuristic(), port.heuristic())
        }
    }

    @Test
    fun compositeRetainsCallerArrayAndAllowsNullForUnresolvedDisplay() {
        val originalNull = JavaGoalComposite::class.java.getConstructor(Array<JavaGoal>::class.java)
            .newInstance(null as Any?)
        val portNull = GoalComposite(null)
        assertEquals(originalNull.toString(), portNull.toString())
        assertEquals(originalNull.hashCode(), portNull.hashCode())
        assertEquals(originalNull.goals(), portNull.goals())
        val originalGoals = arrayOf<JavaGoal>(JavaGoalBlock(1, 2, 3))
        val portGoals = arrayOf<Goal>(GoalBlock(1, 2, 3))
        val original = JavaGoalComposite::class.java.getConstructor(Array<JavaGoal>::class.java)
            .newInstance(originalGoals as Any)
        val port = GoalComposite(portGoals)
        assertEquals(original.isInGoal(1, 2, 3), port.isInGoal(1, 2, 3))
        originalGoals[0] = JavaGoalBlock(-4, -5, -6)
        portGoals[0] = GoalBlock(-4, -5, -6)
        compareAt(original, port, 1, 2, 3)
        compareAt(original, port, -4, -5, -6)
    }

    @Test
    fun runAwayGoalsPreserveDistanceCastsMultipleOriginsAndMaintainY() {
        val sources = arrayOf(BlockPos(-2, -1, 3), BlockPos(2, 1, -3))
        for (distance in doubleArrayOf(-3.5, -0.0, 0.0, 0.5, 1.5, 3.5, 46341.0, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY)) {
            compareCoordinates(JavaGoalRunAway(distance, *sources), GoalRunAway(distance, *sources), sources[0])
            for (maintainY in arrayOf<Int?>(null, -64, 0, Int.MIN_VALUE, Int.MAX_VALUE)) {
                compareCoordinates(JavaGoalRunAway(distance, maintainY, *sources), GoalRunAway(distance, maintainY, *sources), sources[0])
            }
        }
        for (distance in doubleArrayOf(-2.5, 0.0, 0.5, 1.5, 2.5, Double.NaN)) {
            for (maintainY in arrayOf<Int?>(null, -1, 0, 1)) {
                assertBits("run away threshold $distance/$maintainY", JavaGoalRunAway(distance, maintainY, *sources).heuristic(), GoalRunAway(distance, maintainY, *sources).heuristic())
            }
        }
        assertThrows(IllegalArgumentException::class.java) { JavaGoalRunAway(2.0, *emptyArray<BlockPos>()) }
        assertThrows(IllegalArgumentException::class.java) { GoalRunAway(2.0, *emptyArray<BlockPos>()) }
    }

    @Test
    fun directionProjectionPreservesFloatRadianRoundingAndFloorCasts() {
        for (origin in arrayOf(Vec3.ZERO, Vec3(-0.5, -64.0, 0.5), Vec3(3.0E7, 319.0, -3.0E7))) {
            for (yaw in floatArrayOf(-Float.MAX_VALUE, -360f, -180f, -90f, -0.0f, 0.0f, 45f, 90f, 179.99998f, 360f, Float.MAX_VALUE, Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY)) {
                for (distance in doubleArrayOf(-Double.MAX_VALUE, -3.5, -0.0, 0.0, 0.5, 23.75, Double.MAX_VALUE, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY)) {
                    val original = JavaGoalXZ.fromDirection(origin, yaw, distance)
                    val port = GoalXZ.fromDirection(origin, yaw, distance)
                    val description = "projection $origin/$yaw/$distance"
                    assertEquals("$description x", original.getX(), port.getX())
                    assertEquals("$description z", original.getZ(), port.getZ())
                }
            }
        }
    }

    companion object {
        @JvmStatic
        @BeforeClass
        fun initializeRegistries() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }
}
