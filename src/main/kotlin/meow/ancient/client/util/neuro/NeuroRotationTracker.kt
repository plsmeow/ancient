package meow.ancient.client.util.neuro

import net.minecraft.util.Mth
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.*

class NeuroRotationTracker {
    companion object {
        private const val MAX_ATTACK_TICKS = 20.0f
        private const val TEMPERATURE = 0.85f
    }

    private var inferenceState: NeuroModel.InferenceState? = null
    private var stateModel: NeuroModel? = null
    private val features = FloatArray(NeuroModel.FEATURES)
    private var ticksSinceAttack = MAX_ATTACK_TICKS
    private var frozenTicks = 0.0f
    private var prevTargetYaw = 0.0f
    private var prevTargetPitch = 0.0f
    var lastYawError = 0.0f
        private set
    var lastPitchError = 0.0f
        private set
    private var prevYawError = 0.0f
    private var prevPitchError = 0.0f
    private var prevYawDelta = 0.0f
    private var prevPitchDelta = 0.0f
    private var prevYawDelta2 = 0.0f
    private var prevPitchDelta2 = 0.0f
    private var lastStartYaw = 0.0f
    private var lastStartPitch = 0.0f
    private var expectedYaw = 0.0f
    private var expectedPitch = 0.0f
    private var yawRemainder = 0.0
    private var pitchRemainder = 0.0
    private var yawNoise = 0.0f
    private var pitchNoise = 0.0f
    private var aimYaw = 0.0f
    private var aimPitch = 0.0f
    private var desiredAimYaw = 0.0f
    private var desiredAimPitch = 0.0f
    private var aimTicks = 0
    private var fovX = 5.0f
    private var fovY = 15.0f
    private var distance = 3.0
    var isOnTarget = false
        private set
    val frozenTicksValue: Float
        get() = frozenTicks

    fun isInitialized(): Boolean = inferenceState != null

    fun init(model: NeuroModel, currentYaw: Float, currentPitch: Float, targetYaw: Float, targetPitch: Float) {
        reset()
        inferenceState = model.createInferenceState()
        stateModel = model
        prevTargetYaw = targetYaw
        prevTargetPitch = targetPitch
        lastStartYaw = currentYaw
        lastStartPitch = currentPitch
        expectedYaw = currentYaw
        expectedPitch = currentPitch
        lastYawError = Mth.wrapDegrees(targetYaw - currentYaw)
        prevYawError = lastYawError
        lastPitchError = targetPitch - currentPitch
        prevPitchError = lastPitchError
        sampleAim(model)
        aimYaw = desiredAimYaw
        aimPitch = desiredAimPitch
        val random = ThreadLocalRandom.current()
        yawNoise = random.nextGaussian().toFloat()
        pitchNoise = random.nextGaussian().toFloat()
    }

    fun reset() {
        inferenceState = null
        stateModel = null
        features.fill(0.0f)
        ticksSinceAttack = MAX_ATTACK_TICKS
        frozenTicks = 0.0f
        prevTargetYaw = 0.0f
        prevTargetPitch = 0.0f
        lastYawError = 0.0f
        lastPitchError = 0.0f
        prevYawError = 0.0f
        prevPitchError = 0.0f
        prevYawDelta = 0.0f
        prevPitchDelta = 0.0f
        prevYawDelta2 = 0.0f
        prevPitchDelta2 = 0.0f
        lastStartYaw = 0.0f
        lastStartPitch = 0.0f
        expectedYaw = 0.0f
        expectedPitch = 0.0f
        yawRemainder = 0.0
        pitchRemainder = 0.0
        yawNoise = 0.0f
        pitchNoise = 0.0f
        aimYaw = 0.0f
        aimPitch = 0.0f
        desiredAimYaw = 0.0f
        desiredAimPitch = 0.0f
        aimTicks = 0
        fovX = 5.0f
        fovY = 15.0f
        distance = 3.0
        isOnTarget = false
    }

    fun onAttack() {
        ticksSinceAttack = 0.0f
    }

    fun tick() {
        ticksSinceAttack = minOf(ticksSinceAttack + 1.0f, MAX_ATTACK_TICKS)
    }

    fun step(
        model: NeuroModel,
        currentYaw: Float,
        currentPitch: Float,
        targetYaw: Float,
        targetPitch: Float,
        fovX: Float,
        fovY: Float,
        distance: Double,
        speedMultiplier: Float,
        outputDelta: FloatArray,
        settling: Boolean = false
    ): Boolean {
        if (stateModel !== model || inferenceState == null) {
            init(model, currentYaw, currentPitch, targetYaw, targetPitch)
        }
        this.fovX = fovX.coerceAtLeast(0.5f)
        this.fovY = fovY.coerceAtLeast(0.5f)
        this.distance = distance

        if (Mth.wrapDegrees(currentYaw - expectedYaw) != 0.0f || currentPitch != expectedPitch) {
            prevYawDelta = Mth.wrapDegrees(currentYaw - lastStartYaw)
            prevPitchDelta = currentPitch - lastStartPitch
            lastYawError = Mth.wrapDegrees(prevTargetYaw - currentYaw)
            lastPitchError = prevTargetPitch - currentPitch
            frozenTicks = if (prevYawDelta == 0.0f && prevPitchDelta == 0.0f) frozenTicks else 0.0f
        }
        isOnTarget = abs(lastYawError) <= this.fovX && abs(lastPitchError) <= this.fovY

        var gcd = meow.ancient.client.util.rotation.GCDUtil.getGCD()
        if (!gcd.isFinite() || gcd <= 0.0f) gcd = 0.015f
        val targetYawVel = Mth.wrapDegrees(targetYaw - prevTargetYaw)
        val targetPitchVel = targetPitch - prevTargetPitch
        val currentYawError = Mth.wrapDegrees(targetYaw - currentYaw)
        val currentPitchError = targetPitch - currentPitch
        val speed = speedMultiplier.coerceIn(0.1f, 2.0f)
        val yawCap = 55.0f * speed
        val pitchCap = 32.0f * speed
        val accelerationCap = 8.0f * speed
        val jerkCap = 4.0f * speed
        var desiredYaw: Float
        var desiredPitch: Float

        if (settling) {
            desiredYaw = if (abs(currentYawError) <= gcd * 0.5f) 0.0f else currentYawError * 0.35f * speed
            desiredPitch = if (abs(currentPitchError) <= gcd * 0.5f) 0.0f else currentPitchError * 0.35f * speed
        } else {
            computeFeatures(model, targetYawVel, targetPitchVel)
            val modelOutput = model.forward(features, inferenceState!!)
            val random = ThreadLocalRandom.current()
            aimTicks--
            if (aimTicks <= 0) sampleAim(model)
            aimYaw += (desiredAimYaw - aimYaw) * 0.12f
            aimPitch += (desiredAimPitch - aimPitch) * 0.12f
            yawNoise = 0.6f * yawNoise + 0.8f * random.nextGaussian().toFloat()
            pitchNoise = 0.6f * pitchNoise + 0.8f * random.nextGaussian().toFloat()
            val component = 1 + 6 * model.sampleMixture(modelOutput, random.nextFloat())
            val rho = NeuroModel.tanhCorr(modelOutput[component + 5])
            val correlatedPitch = rho * yawNoise + sqrt(maxOf(0.0f, 1.0f - rho * rho)) * pitchNoise
            val sampledYaw = model.sampleCoordinate(modelOutput[component + 1], modelOutput[component + 3], true, yawNoise, TEMPERATURE)
            val sampledPitch = model.sampleCoordinate(modelOutput[component + 2], modelOutput[component + 4], false, correlatedPitch, TEMPERATURE)
            val controlYaw = currentYawError - aimYaw * this.fovX
            val controlPitch = currentPitchError - aimPitch * this.fovY
            val recovery = ((hypot(controlYaw / this.fovX, controlPitch / this.fovY) - 1.0f) / 3.0f).coerceIn(0.0f, 1.0f)
            desiredYaw = (sampledYaw + (controlYaw * 0.35f - sampledYaw) * recovery) * speed
            desiredPitch = (sampledPitch + (controlPitch * 0.35f - sampledPitch) * recovery) * speed
            val freeze = abs(currentYawError) <= this.fovX && abs(currentPitchError) <= this.fovY &&
                hypot(targetYawVel / this.fovX, targetPitchVel / this.fovY) < 0.35f &&
                frozenTicks < model.freezeCut.toFloat() && random.nextFloat() < NeuroModel.sigmoid(modelOutput[0])
            if (freeze) {
                desiredYaw = 0.0f
                desiredPitch = 0.0f
            }
        }
        if (!desiredYaw.isFinite()) desiredYaw = 0.0f
        if (!desiredPitch.isFinite()) desiredPitch = 0.0f
        val desiredSpeed = hypot(desiredYaw / yawCap, desiredPitch / pitchCap)
        if (desiredSpeed > 1.0f) {
            desiredYaw /= desiredSpeed
            desiredPitch /= desiredSpeed
        }
        var accelerationYaw = desiredYaw - prevYawDelta
        var accelerationPitch = desiredPitch - prevPitchDelta
        var magnitude = hypot(accelerationYaw, accelerationPitch)
        if (magnitude > accelerationCap) {
            val scale = accelerationCap / magnitude
            accelerationYaw *= scale
            accelerationPitch *= scale
        }
        val previousAccelerationYaw = prevYawDelta - prevYawDelta2
        val previousAccelerationPitch = prevPitchDelta - prevPitchDelta2
        val jerkYaw = accelerationYaw - previousAccelerationYaw
        val jerkPitch = accelerationPitch - previousAccelerationPitch
        magnitude = hypot(jerkYaw, jerkPitch)
        if (magnitude > jerkCap) {
            val scale = jerkCap / magnitude
            accelerationYaw = previousAccelerationYaw + jerkYaw * scale
            accelerationPitch = previousAccelerationPitch + jerkPitch * scale
        }
        magnitude = hypot(accelerationYaw, accelerationPitch)
        if (magnitude > accelerationCap) {
            val scale = accelerationCap / magnitude
            accelerationYaw *= scale
            accelerationPitch *= scale
        }
        var proposedYaw = prevYawDelta + accelerationYaw
        var proposedPitch = prevPitchDelta + accelerationPitch
        val proposedSpeed = hypot(proposedYaw / yawCap, proposedPitch / pitchCap)
        if (proposedSpeed > 1.0f) {
            proposedYaw /= proposedSpeed
            proposedPitch /= proposedSpeed
        }

        val stepSize = gcd.toDouble()
        val requestedYaw = proposedYaw.toDouble() + yawRemainder
        val requestedPitch = proposedPitch.toDouble() + pitchRemainder
        val yawCounts = floor(requestedYaw / stepSize + 0.5)
        val roundedPitchCounts = floor(requestedPitch / stepSize + 0.5)
        val minPitchCounts = ceil((-90.0 - currentPitch.toDouble()) / stepSize)
        val maxPitchCounts = floor((90.0 - currentPitch.toDouble()) / stepSize)
        var pitchCounts = roundedPitchCounts.coerceIn(minPitchCounts, maxPitchCounts)
        val appliedYaw = (yawCounts * stepSize).toFloat()
        var appliedPitch = (pitchCounts * stepSize).toFloat()
        if (currentPitch + appliedPitch > 90.0f) {
            pitchCounts -= 1.0
            appliedPitch = (pitchCounts * stepSize).toFloat()
        } else if (currentPitch + appliedPitch < -90.0f) {
            pitchCounts += 1.0
            appliedPitch = (pitchCounts * stepSize).toFloat()
        }
        yawRemainder = requestedYaw - yawCounts * stepSize
        pitchRemainder = requestedPitch - roundedPitchCounts * stepSize
        if ((pitchCounts >= maxPitchCounts && pitchRemainder > 0.0) ||
            (pitchCounts <= minPitchCounts && pitchRemainder < 0.0) ||
            (pitchCounts < roundedPitchCounts && pitchRemainder > 0.0) ||
            (pitchCounts > roundedPitchCounts && pitchRemainder < 0.0)) {
            pitchRemainder = 0.0
        }

        prevYawDelta2 = prevYawDelta
        prevPitchDelta2 = prevPitchDelta
        prevYawDelta = appliedYaw
        prevPitchDelta = appliedPitch
        frozenTicks = if (appliedYaw == 0.0f && appliedPitch == 0.0f) {
            minOf(frozenTicks + 1.0f, model.freezeCut.toFloat())
        } else {
            0.0f
        }
        prevYawError = lastYawError
        prevPitchError = lastPitchError
        prevTargetYaw = targetYaw
        prevTargetPitch = targetPitch
        lastStartYaw = currentYaw
        lastStartPitch = currentPitch
        expectedYaw = currentYaw + appliedYaw
        expectedPitch = currentPitch + appliedPitch
        lastYawError = Mth.wrapDegrees(targetYaw - expectedYaw)
        lastPitchError = targetPitch - expectedPitch
        isOnTarget = abs(lastYawError) <= this.fovX && abs(lastPitchError) <= this.fovY
        outputDelta[0] = appliedYaw
        outputDelta[1] = appliedPitch
        return true
    }

    private fun sampleAim(model: NeuroModel) {
        val random = ThreadLocalRandom.current()
        val radius = (0.45f * model.sampleAimError(random.nextFloat())).coerceIn(0.0f, 0.6f)
        val angle = random.nextDouble() * 2.0 * PI
        desiredAimYaw = radius * cos(angle).toFloat()
        desiredAimPitch = radius * sin(angle).toFloat()
        aimTicks = random.nextInt(8, 21)
    }

    private fun computeFeatures(model: NeuroModel, targetYawVel: Float, targetPitchVel: Float) {
        features[0] = asinhScale(lastYawError)
        features[1] = asinhScale(lastPitchError)
        features[2] = asinhScale(Mth.wrapDegrees(lastYawError - prevYawError))
        features[3] = asinhScale(lastPitchError - prevPitchError)
        features[4] = asinhScale(targetYawVel)
        features[5] = asinhScale(targetPitchVel)
        features[6] = asinhScale(prevYawDelta)
        features[7] = asinhScale(prevPitchDelta)
        features[8] = asinhScale(prevYawDelta2)
        features[9] = asinhScale(prevPitchDelta2)
        features[10] = asinhScale(lastYawError / fovX)
        features[11] = asinhScale(lastPitchError / fovY)
        features[12] = (ln(maxOf(distance, 0.05) + 0.5) / 2.0).toFloat()
        features[13] = (ln(fovX.toDouble()) / 3.0).toFloat()
        features[14] = if (isOnTarget) 1.0f else 0.0f
        features[15] = ticksSinceAttack / MAX_ATTACK_TICKS
        features[16] = if (model.freezeCut > 0) frozenTicks / model.freezeCut.toFloat() else 0.0f
    }

    private fun asinhScale(f: Float): Float {
        if (!f.isFinite()) return 0.0f
        val magnitude = abs(f)
        return ln(magnitude + sqrt(magnitude.toDouble() * magnitude + 1.0)).toFloat() / 3.0f * f.sign
    }
}
