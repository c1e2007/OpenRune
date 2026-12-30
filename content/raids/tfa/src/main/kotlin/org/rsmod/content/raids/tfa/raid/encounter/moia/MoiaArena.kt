package org.rsmod.content.raids.tfa.raid.encounter.moia

import org.rsmod.api.player.isValidTarget
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.map.CoordGrid

/**
 * Moia's room (The Fractured Archive, west wing). Offsets are from the centre of the fenced 9x9
 * fighting square (real tile 4063,5663), so an instance copy works. Timings and tiles come from
 * five recorded kills; see `moia-build-guide.md`. Figures marked "guess" were never recorded.
 */
internal object MoiaArena {
    const val CENTRE_X = 4063
    const val CENTRE_Z = 5663
    const val ENTRY_X = 4080
    const val ENTRY_Z = 5663

    const val HALF = 4
    const val ARENA_ENTRY_DX = 3

    val SPAWN_WEST = -8 to -1
    val SPAWN_NORTH = -1 to 6
    val MIDDLE = -1 to -1

    val OPENING_MINIONS =
        listOf(-4 to 4, 4 to 4, 0 to 2, 0 to 0, 0 to -2, 4 to 0, -4 to -4, 4 to -4)

    val CHANT_MINIONS =
        listOf(2 to 2, -2 to 2, 0 to 3, -4 to 0, -2 to -2, 0 to -3, 2 to -2, 4 to 0)

    val REINFORCE_TILES = listOf(-4 to 4, 0 to 2)

    const val DAGGER_MAX = 25 // guess
    const val ORB_MAX = 35
    const val MINION_MAX = 16
    const val MINION_POISON = 2
    const val MINION_POISON_ONE_IN = 4 // guess
    const val MINION_ATTACK_RATE = 6 // guess
    const val MINION_RANGE = 8
    const val DETONATE_PER_MINION = 8 // guess
    const val DETONATE_CAP = 40 // guess

    fun inside(centre: CoordGrid, tile: CoordGrid): Boolean =
        tile.level == centre.level &&
            tile.x in centre.x - HALF..centre.x + HALF &&
            tile.z in centre.z - HALF..centre.z + HALF

    fun players(centre: CoordGrid, players: PlayerList): List<Player> =
        players.filter { it.isValidTarget() && inside(centre, it.coords) }

    fun tile(centre: CoordGrid, offset: Pair<Int, Int>): CoordGrid =
        centre.translate(offset.first, offset.second)
}
