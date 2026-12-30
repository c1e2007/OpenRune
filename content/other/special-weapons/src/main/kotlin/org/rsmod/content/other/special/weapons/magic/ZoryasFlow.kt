package org.rsmod.content.other.special.weapons.magic

import kotlin.math.min
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.game.entity.Player

/** Zorya's flow: the attacks Zorya's tome stores after its special lands. */
object ZoryasFlow {
    const val STACKS = "varp.zoryas_tome_stacks"
    const val TIMER = "timer.zoryas_tome_flow"
    const val DURATION = 50
    const val ADDED = 3
    const val MAX_STACKS = 5
    const val BUFFED_DELAY = 2
    const val SPECIAL_DELAY = 3
    const val ACCURACY = 2.5
    const val DAMAGE = 1.6
    const val STACKED_ACCURACY = 4.0
    const val STACKED_DAMAGE = 2.2

    fun stored(player: Player): Int = player.vars[STACKS]

    fun store(access: ProtectedAccess) {
        access.vars[STACKS] = min(MAX_STACKS, access.vars[STACKS] + ADDED)
        access.softTimer(TIMER, DURATION)
    }

    fun spend(access: ProtectedAccess): Boolean {
        val stored = access.vars[STACKS]
        if (stored <= 0) {
            return false
        }
        access.vars[STACKS] = stored - 1
        access.softTimer(TIMER, DURATION)
        return true
    }
}
