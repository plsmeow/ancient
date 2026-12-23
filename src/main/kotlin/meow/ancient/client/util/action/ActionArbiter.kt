package meow.ancient.client.util.action

enum class ActionGroup { MANUAL, COMBAT, MINING, UTILITY }

internal enum class ActionChannel { INTERACTION, DESTROY }

data class ActionOwner(val name: String, val group: ActionGroup, val priority: Int, val helper: Boolean = false) {
    internal val channel: ActionChannel
        get() = if (group == ActionGroup.MINING) ActionChannel.DESTROY else ActionChannel.INTERACTION

    internal fun assists(other: ActionOwner): Boolean = helper && group == other.group

    companion object {
        internal fun forModule(className: String): ActionOwner {
            val name = className.substringAfterLast('.').substringBefore('$').removeSuffix("Module")
            val helper = name in setOf("AutoMace", "BreachSwap", "MaceKill", "TpAura")
            return when {
                // Item-use binds must work even if an aura has a target or already attacked this tick.
                name in setOf("ClickPearl", "WindPearl", "ElytraHelper", "Phase", "FtHelper", "HwHelper", "SpearLungeBind") ->
                    ActionOwner(name, ActionGroup.MANUAL, 1000)
                name == "SpearLunge" -> ActionOwner(name, ActionGroup.COMBAT, 350)
                name == "SpearKill" -> ActionOwner(name, ActionGroup.COMBAT, 330)
                name == "MaceTarget" -> ActionOwner(name, ActionGroup.COMBAT, 310, helper = true)
                name == "AutoPotion" -> ActionOwner(name, ActionGroup.COMBAT, 950)
                name == "Scaffold" -> ActionOwner(name, ActionGroup.UTILITY, 600)
                name == "SelfTrap" -> ActionOwner(name, ActionGroup.COMBAT, 440)
                name == "AutoWeb" -> ActionOwner(name, ActionGroup.COMBAT, 315)
                name == "Surround" -> ActionOwner(name, ActionGroup.COMBAT, 450)
                name == "CrystalAura" -> ActionOwner(name, ActionGroup.COMBAT, 323)
                name == "AnchorAura" -> ActionOwner(name, ActionGroup.COMBAT, 322)
                name == "CrystalTerrain" -> ActionOwner(name, ActionGroup.MINING, 321)
                name == "CrystalTerrainBoost" -> ActionOwner(name, ActionGroup.MINING, 324)
                name == "HitAura" -> ActionOwner(name, ActionGroup.COMBAT, 320)
                name == "TriggerBot" -> ActionOwner(name, ActionGroup.COMBAT, 300)
                className.contains(".combat.") -> ActionOwner(name, ActionGroup.COMBAT, 310, helper)
                name == "PacketMine" -> ActionOwner(name, ActionGroup.MINING, 900)
                else -> ActionOwner(name, ActionGroup.UTILITY, 100)
            }
        }
    }
}

/** A committed action cannot be preempted by a different automation halfway through its tick. */
internal class ActionArbiter {
    private val committed = arrayOfNulls<ActionOwner>(ActionChannel.entries.size)
    private val slotUsers = HashSet<ActionOwner>()
    private var claimedSlot = -1
    var slotOwner: ActionOwner? = null
        private set
    var lastBlocked = ""
        private set
    var blockedCount = 0L
        private set

    fun beginTick() {
        committed.fill(null)
        releaseSlot()
    }

    fun committed(channel: ActionChannel): ActionOwner? = committed[channel.ordinal]

    fun blockReason(owner: ActionOwner, preferred: ActionOwner?, channel: ActionChannel = owner.channel): String? {
        val active = committed(channel)
        return when {
            owner.group == ActionGroup.MANUAL || active == owner -> null
            active != null && !owner.assists(active) -> "${active.name} already acted"
            preferred != null && preferred.priority > owner.priority && !owner.assists(preferred) -> "${preferred.name} has priority"
            else -> null
        }
    }

    fun canAct(owner: ActionOwner, preferred: ActionOwner?, channel: ActionChannel = owner.channel): Boolean {
        val reason = blockReason(owner, preferred, channel)
        if (reason == null) return true
        lastBlocked = "${owner.name}: $reason"
        blockedCount++
        return false
    }

    fun commit(owner: ActionOwner, channel: ActionChannel = owner.channel) {
        if (committed(channel) == null || owner.group == ActionGroup.MANUAL) committed[channel.ordinal] = owner
    }

    fun canClaimSlot(owner: ActionOwner, slot: Int, serverSlot: Int): Boolean {
        val active = slotOwner ?: return true
        return slot == serverSlot || claimedSlot != serverSlot || owner == active ||
            owner.group == ActionGroup.MANUAL || owner.priority > active.priority || owner.assists(active)
    }

    fun claimSlot(owner: ActionOwner, slot: Int) {
        if (slot != claimedSlot) releaseSlot()
        claimedSlot = slot
        slotUsers.add(owner)
        if (owner.priority > (slotOwner?.priority ?: -1)) slotOwner = owner
    }

    fun usesSlot(owner: ActionOwner, slot: Int): Boolean = slot == claimedSlot && owner in slotUsers

    fun releaseSlot() {
        slotOwner = null
        claimedSlot = -1
        slotUsers.clear()
    }

    fun reset() {
        beginTick()
        lastBlocked = ""
        blockedCount = 0
    }
}
