package org.rsmod.content.other.special.weapons.shield

import kotlin.math.min

/** The rondache's timers. The charges themselves live in `varbit.rondache_charges`. */
class RondacheState {
    var armed = false
        private set

    private var nextChargeAt = 0
    private var cooldownUntil = 0
    private var decayAt = 0

    fun arm() {
        armed = true
    }

    /** @return how much of [damage] the shield takes off. */
    fun mitigation(damage: Int): Int = if (armed) min(damage, MAX_MITIGATION) else 0

    fun charge(charges: Int, mitigated: Int, clock: Int): Int {
        if (mitigated <= 0 || clock < nextChargeAt || clock < cooldownUntil) {
            return charges
        }
        nextChargeAt = clock + CHARGE_INTERVAL
        if (charges == 0) {
            decayAt = clock + DECAY_INTERVAL
        }
        return min(MAX_CHARGES, charges + mitigated)
    }

    fun decay(charges: Int, clock: Int): Int {
        if (charges == 0 || clock < decayAt) {
            return charges
        }
        decayAt = clock + DECAY_INTERVAL
        return charges - 1
    }

    fun spend(clock: Int) {
        cooldownUntil = clock + SPECIAL_COOLDOWN
    }

    companion object {
        const val MAX_CHARGES = 20
        const val SPECIAL_CHARGES = 10
        private const val MAX_MITIGATION = 2
        private const val CHARGE_INTERVAL = 2
        private const val SPECIAL_COOLDOWN = 13
        private const val DECAY_INTERVAL = 50

        fun slamDamage(charges: Int): Int = charges + charges * charges / 100

        /** Scales an attack roll as if each charge added 6 to the crush [bonus]. */
        fun accuracyMultiplier(bonus: Int, charges: Int): Double =
            (bonus + 64 + charges * 6) / (bonus + 64).coerceAtLeast(1).toDouble()
    }
}
