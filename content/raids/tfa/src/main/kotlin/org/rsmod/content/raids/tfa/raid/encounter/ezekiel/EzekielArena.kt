package org.rsmod.content.raids.tfa.raid.encounter.ezekiel

import org.rsmod.api.bosses.dsl.area
import org.rsmod.api.bosses.dsl.spawnTile
import org.rsmod.api.bosses.spec.Area
import org.rsmod.api.player.isValidTarget
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.map.CoordGrid

internal object EzekielVarns {
    const val HP_MAX = "varn.ezekiel_hp_max"
    const val WEAKENED = "varn.ezekiel_weakened"
    const val FINALE = "varn.ezekiel_finale"
    const val DEAD = "varn.ezekiel_dead"
    const val DONE = "varn.ezekiel_done"
}

/** The side a sword enters from; it flies across the arena away from that side. */
internal enum class SwordSide(val dx: Int, val dz: Int) {
    NORTH(0, -1),
    SOUTH(0, 1),
    WEST(1, 0),
    EAST(-1, 0);

    val vertical: Boolean
        get() = dx == 0
}

/** One sword of a pattern: its side, its lane's first tile offset, and its stagger in ticks. */
internal data class SwordPlacement(val side: SwordSide, val lane: Int, val stagger: Int = 0)

internal data class SwordPattern(val swords: List<SwordPlacement>)

/** A finale sword on his footprint: its tile, its animations, its lightning sound and safe row. */
internal data class FinaleSword(
    val dx: Int,
    val dz: Int,
    val drop: String,
    val idle: String?,
    val telegraph: String,
    val despawn: String,
    val synth: String,
    val safe: List<Pair<Int, Int>>,
)

/** A finale flash on his north side, shown on the floor: its tile and the safe pen tiles. */
internal data class FinaleFlash(
    val dx: Int,
    val dz: Int,
    val telegraph: String,
    val synth: String,
    val safe: List<Pair<Int, Int>>,
)

/** A fence sword round the pen: its offset and its drop/idle animations (captured). */
internal data class FenceSword(val dx: Int, val dz: Int, val drop: String, val idle: String)

/**
 * Everything here is relative to Ezekiel's spawn tile (`origin`), so an instance copy works. The
 * tsps capture (`Ezekiel.FracturedArchive.js`) gives absolute tiles; spawn is 4062,5537.
 */
internal object EzekielArena {
    const val ENTRY_X = 4079
    const val ENTRY_Z = 5536
    const val SPAWN_X = 4062
    const val SPAWN_Z = 5537
    const val REACH = 30

    const val SIZE = 3
    const val SWORD_SIZE = 3
    const val ARENA_SW_DX = -6
    const val ARENA_SW_DZ = -9
    const val ARENA_NE_DX = 6
    const val ARENA_NE_DZ = 3
    const val SWORD_FLIGHT = 12

    const val FINALE_DX = -3
    const val FINALE_DZ = -3
    const val WALL_SW_DX = -3
    const val WALL_SW_DZ = -6
    const val WALL_NE_DX = 5
    const val WALL_NE_DZ = 2
    const val PEN_SW_DX = 0
    const val PEN_SW_DZ = -3
    const val PEN_NE_DX = 2
    const val PEN_NE_DZ = -1

    // Every damage figure is a tsps estimate. tunable
    const val MELEE_MAX = 35
    const val MELEE_PRAYER_LEAK = 30
    const val MAGIC_MAX = 25
    const val STAR_MIN = 12
    const val STAR_MAX = 27
    const val SWORD_MAX = 45
    const val SWORD_ON_HIM = 30
    const val BARRAGE_PRAYED_MIN = 3
    const val BARRAGE_PRAYED_MAX = 12
    const val BARRAGE_MIN = 15
    const val BARRAGE_MAX = 21
    const val NORTH_FLASH_ONE_IN = 4
    const val BLEED_HITS_DAMAGE = 2
    const val HEAL_PERCENT = 5

    /** Charge at which a sword's damage doubles. tunable */
    const val CHARGE_FULL = 32

    private const val MAP_SQUARE_MASK = 63

    val AREA: Area = area(spawnTile(ARENA_SW_DX, ARENA_SW_DZ), spawnTile(ARENA_NE_DX, ARENA_NE_DZ))

    val OPENING_LINES =
        listOf(
            "To stand against good is to be evil, regardless of reason.",
            "Your defence of this place ends with me.",
            "You choose to stand against me? Fall then.",
        )

    /** Said with any volley; none is tied to a pattern. */
    val SWORD_LINES =
        listOf("Divine consequence!", "Your evil plots end at me!", "Divine judgement!")

    private fun cross(x: Int, z: Int) =
        SwordPattern(
            listOf(
                SwordPlacement(SwordSide.NORTH, x),
                SwordPlacement(SwordSide.SOUTH, x),
                SwordPlacement(SwordSide.WEST, z),
                SwordPlacement(SwordSide.EAST, z),
            )
        )

    private fun trio(side: SwordSide, vararg lanes: Int) =
        SwordPattern(lanes.mapIndexed { i, lane -> SwordPlacement(side, lane, i) })

    private fun flanks(first: Int, second: Int) =
        SwordPattern(
            listOf(
                SwordPlacement(SwordSide.WEST, first),
                SwordPlacement(SwordSide.EAST, first),
                SwordPlacement(SwordSide.WEST, second),
                SwordPlacement(SwordSide.EAST, second),
            )
        )

    /** Each pattern with how often it came up in 25 recorded volleys. */
    private val PATTERNS =
        listOf(
            trio(SwordSide.WEST, -6, -3, 0) to 9,
            cross(-3, -3) to 8,
            cross(-3, 0) to 2,
            cross(3, 0) to 1,
            trio(SwordSide.NORTH, -3, 0, 3) to 2,
            flanks(-5, 0) to 1,
            flanks(-5, -1) to 1,
            cross(0, -6) to 1,
        )

    fun patterns(pick: (Int) -> Int): SwordPattern {
        var roll = pick(PATTERNS.sumOf { it.second })
        for ((pattern, weight) in PATTERNS) {
            roll -= weight
            if (roll < 0) return pattern
        }
        return PATTERNS.first().first
    }

    val FENCE =
        listOf(
            FenceSword(
                3,
                0,
                "seq.vfx_ezekiel_sword_fence_drop03",
                "seq.vfx_ezekiel_sword_fence_idle03",
            ),
            FenceSword(
                -3,
                0,
                "seq.vfx_ezekiel_sword_fence_drop01",
                "seq.vfx_ezekiel_sword_fence_idle01",
            ),
            FenceSword(
                0,
                0,
                "seq.vfx_ezekiel_sword_fence_drop02",
                "seq.vfx_ezekiel_sword_fence_idle02",
            ),
            FenceSword(
                -3,
                -6,
                "seq.vfx_ezekiel_sword_fence_drop06",
                "seq.vfx_ezekiel_sword_fence_idle06",
            ),
            FenceSword(
                0,
                -6,
                "seq.vfx_ezekiel_sword_fence_drop07",
                "seq.vfx_ezekiel_sword_fence_idle07",
            ),
            FenceSword(
                3,
                -3,
                "seq.vfx_ezekiel_sword_fence_drop04",
                "seq.vfx_ezekiel_sword_fence_idle04",
            ),
            FenceSword(
                3,
                -6,
                "seq.vfx_ezekiel_sword_fence_drop01",
                "seq.vfx_ezekiel_sword_fence_idle01",
            ),
        )

    val FINALE_SWORDS =
        listOf(
            FinaleSword(
                dx = -2,
                dz = -1,
                drop = "seq.vfx_ezekiel_finale_sword_drop03",
                idle = "seq.vfx_ezekiel_finale_sword_idle03",
                telegraph = "spotanim.vfx_ezekiel_sword_telegraph03",
                despawn = "seq.vfx_ezekiel_finale_sword_despawn03",
                synth = "synth.tfa_ezekiel_finale_east",
                safe = listOf(1 to -1, 2 to -1),
            ),
            FinaleSword(
                dx = -1,
                dz = -2,
                drop = "seq.vfx_ezekiel_finale_sword_drop01",
                idle = null,
                telegraph = "spotanim.vfx_ezekiel_sword_telegraph01",
                despawn = "seq.vfx_ezekiel_finale_sword_despawn01",
                synth = "synth.tfa_ezekiel_finale_north_01",
                safe = listOf(2 to -3, 2 to -2, 2 to -1),
            ),
            FinaleSword(
                dx = -2,
                dz = -3,
                drop = "seq.vfx_ezekiel_finale_sword_drop04",
                idle = "seq.vfx_ezekiel_finale_sword_idle04",
                telegraph = "spotanim.vfx_ezekiel_sword_telegraph04",
                despawn = "seq.vfx_ezekiel_finale_sword_despawn04",
                synth = "synth.tfa_ezekiel_finale_west",
                safe = listOf(1 to -3, 2 to -3),
            ),
        )

    val NORTH_FLASHES =
        listOf(
            FinaleFlash(
                dx = 1,
                dz = 0,
                telegraph = "spotanim.vfx_ezekiel_sword_telegraph01",
                synth = "synth.tfa_ezekiel_finale_north_01",
                safe = listOf(0 to -3, 1 to -3, 2 to -3),
            ),
            FinaleFlash(
                dx = 2,
                dz = 1,
                telegraph = "spotanim.vfx_ezekiel_sword_telegraph03",
                synth = "synth.tfa_ezekiel_finale_east",
                safe = listOf(2 to -3, 2 to -2),
            ),
            FinaleFlash(
                dx = 0,
                dz = 1,
                telegraph = "spotanim.vfx_ezekiel_sword_telegraph04",
                synth = "synth.tfa_ezekiel_finale_west",
                safe = listOf(0 to -3, 0 to -2),
            ),
        )

    fun inArena(origin: CoordGrid, tile: CoordGrid): Boolean {
        val dx = tile.x - origin.x
        val dz = tile.z - origin.z
        return tile.level == origin.level &&
            dx in ARENA_SW_DX..ARENA_NE_DX &&
            dz in ARENA_SW_DZ..ARENA_NE_DZ
    }

    fun inRoom(origin: CoordGrid, tile: CoordGrid): Boolean {
        val swX = origin.x - (SPAWN_X and MAP_SQUARE_MASK)
        val swZ = origin.z - (SPAWN_Z and MAP_SQUARE_MASK)
        return tile.level == origin.level &&
            tile.x in swX..swX + MAP_SQUARE_MASK &&
            tile.z in swZ..swZ + MAP_SQUARE_MASK
    }

    fun inPen(origin: CoordGrid, tile: CoordGrid): Boolean {
        val dx = tile.x - origin.x
        val dz = tile.z - origin.z
        return tile.level == origin.level &&
            dx in PEN_SW_DX..PEN_NE_DX &&
            dz in PEN_SW_DZ..PEN_NE_DZ
    }

    fun players(origin: CoordGrid, playerList: PlayerList): List<Player> =
        playerList.filter { it.isValidTarget() && inArena(origin, it.coords) }

    fun penTiles(origin: CoordGrid): List<CoordGrid> = buildList {
        for (dx in PEN_SW_DX..PEN_NE_DX) {
            for (dz in PEN_SW_DZ..PEN_NE_DZ) add(origin.translate(dx, dz))
        }
    }

    /** The 9x9 round his finale tile, less the pen: blocked while the finale lasts. */
    fun wallTiles(origin: CoordGrid): List<CoordGrid> = buildList {
        for (dx in WALL_SW_DX..WALL_NE_DX) {
            for (dz in WALL_SW_DZ..WALL_NE_DZ) {
                if (dx in PEN_SW_DX..PEN_NE_DX && dz in PEN_SW_DZ..PEN_NE_DZ) continue
                add(origin.translate(dx, dz))
            }
        }
    }

    /** Chebyshev distance from his 3x3 footprint at [sw] to [tile]; 0 inside it. */
    fun footprintDistance(sw: CoordGrid, tile: CoordGrid): Int {
        val dx = maxOf(sw.x - tile.x, 0, tile.x - (sw.x + SIZE - 1))
        val dz = maxOf(sw.z - tile.z, 0, tile.z - (sw.z + SIZE - 1))
        return maxOf(dx, dz)
    }

    /** The ring touching his 3x3, less the three tiles on the side away from [toward]. */
    fun cleaveTiles(sw: CoordGrid, toward: CoordGrid): List<CoordGrid> {
        val last = SIZE - 1
        val dx = if (toward.x < sw.x) -1 else if (toward.x > sw.x + last) 1 else 0
        val dz = if (toward.z < sw.z) -1 else if (toward.z > sw.z + last) 1 else 0
        // The side behind him: the axis the target is off, the vertical one when off both.
        val behindZ = if (dz != 0) (if (dz > 0) -1 else SIZE) else null
        val behindX = if (dz == 0 && dx != 0) (if (dx > 0) -1 else SIZE) else null
        return buildList {
            for (x in -1..SIZE) {
                for (z in -1..SIZE) {
                    if (x in 0..last && z in 0..last) continue
                    if (behindZ != null && z == behindZ && x in 0..last) continue
                    if (behindX != null && x == behindX && z in 0..last) continue
                    add(sw.translate(x, z))
                }
            }
        }
    }

    /** The star's four waves, as offsets from his south-west tile. */
    private val STAR_WAVES =
        listOf(
            listOf(-1 to -1, -1 to 0, -1 to 1, -1 to 2, -1 to 3, 0 to -1, 0 to 3, 1 to -1, 1 to 3, 2 to -1, 2 to 3, 3 to -1, 3 to 0, 3 to 1, 3 to 2, 3 to 3),
            listOf(-2 to 0, -2 to 1, -2 to 2, 0 to -2, 0 to 4, 1 to -2, 1 to 4, 2 to -2, 2 to 4, 4 to 0, 4 to 1, 4 to 2),
            listOf(-3 to 1, 1 to -3, 1 to 5, 5 to 1),
            listOf(-4 to 1, 1 to -4, 1 to 6, 6 to 1),
        )

    fun starTiles(sw: CoordGrid, step: Int? = null): List<CoordGrid> =
        STAR_WAVES.filterIndexed { index, _ -> step == null || index == step - 1 }
            .flatten()
            .map { (x, z) -> sw.translate(x, z) }

    /** The tile a sword is raised on: its lane's first tile at the edge of [side]. */
    fun swordStart(origin: CoordGrid, placement: SwordPlacement): CoordGrid =
        when (placement.side) {
            SwordSide.NORTH -> origin.translate(placement.lane, ARENA_NE_DZ)
            SwordSide.SOUTH -> origin.translate(placement.lane, ARENA_SW_DZ)
            SwordSide.WEST -> origin.translate(ARENA_SW_DX, placement.lane)
            SwordSide.EAST -> origin.translate(ARENA_NE_DX, placement.lane)
        }

    fun swordEnd(start: CoordGrid, side: SwordSide): CoordGrid =
        start.translate(side.dx * SWORD_FLIGHT, side.dz * SWORD_FLIGHT)

    /** Whether [tile] is in the three-wide lane a sword starting at [start] flies along. */
    fun inLane(start: CoordGrid, side: SwordSide, tile: CoordGrid): Boolean =
        if (side.vertical) tile.x in start.x until start.x + SWORD_SIZE
        else tile.z in start.z until start.z + SWORD_SIZE

    /** Whether the lane crosses his footprint at [sw]. */
    fun laneCrosses(start: CoordGrid, side: SwordSide, sw: CoordGrid): Boolean =
        if (side.vertical) start.x <= sw.x + SIZE - 1 && start.x + SWORD_SIZE - 1 >= sw.x
        else start.z <= sw.z + SIZE - 1 && start.z + SWORD_SIZE - 1 >= sw.z
}
