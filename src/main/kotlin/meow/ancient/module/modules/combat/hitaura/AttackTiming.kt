package meow.ancient.module.modules.combat.hitaura

/** Timing decisions contain no world access, so prediction cannot mutate the attack clock. */
internal object AttackTiming {
    const val COOLDOWN_THRESHOLD = 1f
    // Update runs before physics: one tick predicts the current attack, two prepare its prior movement.
    const val ATTACK_PREPARATION_TICKS = 1
    const val SPRINT_PREPARATION_TICKS = 2

    fun charge(ticks: Int, attackSpeed: Double, ahead: Float = 0f): Float {
        if (!attackSpeed.isFinite() || attackSpeed <= 0.0) return 0f
        return ((ticks.coerceAtLeast(0) + 0.5 + ahead.coerceAtLeast(0f)) * attackSpeed / 20.0)
            .toFloat().coerceIn(0f, 1f)
    }

    fun requiresCrit(onlyCrits: Boolean, smartCrits: Boolean, smash: Boolean, blocked: Boolean,
                     onGround: Boolean, jump: Boolean, serverOnGround: Boolean): Boolean =
        onlyCrits && !smash && !blocked && !(smartCrits && onGround && serverOnGround && !jump)

    fun fallingCrit(fall: Double, onGround: Boolean, sprinting: Boolean, sprintWillStop: Boolean): Boolean =
        !onGround && fall.isFinite() && fall > 0.0 && (!sprinting || sprintWillStop)

    fun sprintReady(localSprinting: Boolean, serverSprinting: Boolean, movementSprinting: Boolean): Boolean =
        !localSprinting && !serverSprinting && !movementSprinting
}

/** Aura crit policy and cooldown threshold from Pan4ur/ThunderHack-Recode (49c76bcc). */
internal object ThunderHackTiming {
    const val COOLDOWN_THRESHOLD = 0.9f

    fun requiresCrit(onlyCrits: Boolean, smartCrits: Boolean, smash: Boolean, blocked: Boolean,
                     jump: Boolean): Boolean =
        onlyCrits && !smash && !blocked && !(smartCrits && !jump)

    fun canPrepareCrit(onGround: Boolean, jump: Boolean): Boolean = !onGround || jump

    fun canPrepareSprintReset(requiresCrit: Boolean, onGround: Boolean, jump: Boolean, geometryReady: Boolean): Boolean =
        if (requiresCrit) canPrepareCrit(onGround, jump) else geometryReady

    fun charged(ticks: Int, attackSpeed: Double): Boolean =
        AttackTiming.charge(ticks, attackSpeed) >= COOLDOWN_THRESHOLD
}

/** Real time limits charge even when client ticks run faster or another accepted action resets it. */
internal class AttackCooldownClock {
    private var restartNanos: Long? = null

    fun reset() { restartNanos = null }
    fun restart(now: Long) { restartNanos = now }
    fun elapsedTicks(now: Long, aheadNanos: Long = 0L): Int = restartNanos?.let {
        val elapsed = (now - it + aheadNanos.coerceAtLeast(0L)).coerceAtLeast(0L)
        // Round to a whole server tick: 599 ms between client ticks must not become eleven sword ticks.
        val whole = elapsed / 50_000_000L
        val fraction = if (elapsed % 50_000_000L >= 25_000_000L) 1 else 0
        (whole + fraction).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    } ?: Int.MAX_VALUE
}

internal class AttackClickClock {
    private var lastClick: Long? = null
    private var delayNanos = 0L

    fun reset() { lastClick = null; delayNanos = 0L }
    fun ready(now: Long, aheadNanos: Long = 0L): Boolean =
        lastClick?.let { now - it + aheadNanos.coerceAtLeast(0L) >= delayNanos } ?: true

    fun clicked(now: Long, delayMs: Long) {
        lastClick = now
        delayNanos = delayMs.coerceIn(1L, 1000L) * 1_000_000L
    }
}
