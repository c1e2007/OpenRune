package org.rsmod.content.minigames.colosseum

import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ColosseumLogicTest {
    @Test
    fun `wave starting npcs follow strict turn order`() {
        val mods = ModifierSet()
        val wave11 = ColosseumWaves.startingNpcs(11, mods, Random(1))
        assertEquals(
            listOf(
                ColosseumNpcs.BERSERKER,
                ColosseumNpcs.ARCHER,
                ColosseumNpcs.SEER,
                ColosseumNpcs.MANTICORE,
                ColosseumNpcs.MANTICORE,
                ColosseumNpcs.JAVELIN,
                ColosseumNpcs.SHOCKWAVE,
            ),
            wave11,
        )
    }

    @Test
    fun `paired reinforcements place melee before shaman on distinct gate columns`() {
        val mods = ModifierSet()
        val wave10 = ColosseumWaves.reinforcements(10, mods)
        assertEquals(listOf(ColosseumNpcs.MINOTAUR, ColosseumNpcs.SHAMAN), wave10)

        val spawns = ColosseumWaves.placeReinforcements(wave10, ArenaTile(1824, 3106), Random(7))
        assertEquals(2, spawns.size)
        assertEquals(3120, spawns[0].z)
        assertEquals(3120, spawns[1].z)
        assertTrue(spawns[0].x != spawns[1].x)
    }

    @Test
    fun `wave 1 offers relentless blasphemy frailty and wave 12 excludes unchosen mantimayhem`() {
        val mods = ModifierSet()
        assertEquals(
            listOf(
                ColosseumModifier.BLASPHEMY,
                ColosseumModifier.RELENTLESS,
                ColosseumModifier.FRAILTY,
            ),
            mods.offer(1, Random(1)),
        )
        repeat(50) { seed ->
            val offer = mods.offer(12, Random(seed))
            assertFalse(ColosseumModifier.MANTIMAYHEM in offer)
            assertFalse(ColosseumModifier.DYNAMIC_DUO in offer)
        }
    }

    @Test
    fun `sol shield safe rings exclude ring 4 on shield 1 and ring 5 on shield 2`() {
        val sol = ArenaTile(1823, 3108)
        val shield1 = ColosseumSolPatterns.shield(sol, second = false)
        val shield2 = ColosseumSolPatterns.shield(sol, second = true)
        assertTrue(shield1.none { it.ring == 4 })
        assertTrue(shield2.none { it.ring == 5 })
    }
}
