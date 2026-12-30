package org.rsmod.content.other.special.weapons.shield

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RondacheStateTest {
    @Test
    fun `does nothing until the wearer has attacked`() {
        val state = RondacheState()
        assertEquals(0, state.mitigation(10))
        state.arm()
        assertEquals(2, state.mitigation(10))
        assertEquals(1, state.mitigation(1))
    }

    @Test
    fun `charges once per two ticks, caps and waits out the special`() {
        val state = RondacheState()
        assertEquals(2, state.charge(0, 2, clock = 100))
        assertEquals(2, state.charge(2, 2, clock = 101))
        assertEquals(4, state.charge(2, 2, clock = 102))
        assertEquals(20, state.charge(19, 2, clock = 104))
        state.spend(clock = 200)
        assertEquals(0, state.charge(0, 2, clock = 212))
        assertEquals(2, state.charge(0, 2, clock = 213))
    }

    @Test
    fun `loses a charge every fifty ticks`() {
        val state = RondacheState()
        state.charge(0, 2, clock = 100)
        assertEquals(2, state.decay(2, clock = 149))
        assertEquals(1, state.decay(2, clock = 150))
        assertEquals(1, state.decay(1, clock = 151))
    }

    @Test
    fun `slam damage and accuracy scale with charges`() {
        assertEquals(11, RondacheState.slamDamage(10))
        assertEquals(24, RondacheState.slamDamage(20))
        assertEquals(1.9375, RondacheState.accuracyMultiplier(64, 20))
    }
}
