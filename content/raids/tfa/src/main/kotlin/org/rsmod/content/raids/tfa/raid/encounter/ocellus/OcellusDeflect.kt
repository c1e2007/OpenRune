package org.rsmod.content.raids.tfa.raid.encounter.ocellus

import dev.openrune.types.MoveRestrict
import dev.openrune.types.NpcMode
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.player.hit.queueHit
import org.rsmod.game.entity.Npc
import org.rsmod.game.hit.HitType
import org.rsmod.map.CoordGrid

internal class OcellusDeflect(private val deps: BossDeps) {
    private val carriers = HashMap<Npc, Carrier>()

    fun register() {
        deps.extensionRegistry.register(START) { start(it.npc, it.params as Style) }
        deps.extensionRegistry.register(END) { end(it.npc) }
    }

    fun clear() {
        for (carrier in carriers.values) remove(carrier)
        carriers.clear()
    }

    enum class Style {
        Ranged,
        Melee,
    }

    private enum class Phase {
        Start,
        Loop,
        End,
    }

    private class Carrier(val npc: Npc, val style: Style, val quadrant: Int)

    private fun start(boss: Npc, style: Style) {
        carriers.remove(boss)?.let(::remove)
        val centre = boss.coords.translate(boss.size / 2, boss.size / 2)
        val npc = Npc(CARRIER, centre)
        npc.moveRestrict = MoveRestrict.NoMove
        npc.mode = NpcMode.None
        deps.npcRepo.add(npc, Int.MAX_VALUE)
        val carrier = Carrier(npc, style, quadrant(boss))
        carriers[boss] = carrier
        npc.spotanim(spot(carrier, Phase.Start))
        loop(boss, carrier)
        burn(boss, carrier)
    }

    private fun burn(boss: Npc, carrier: Carrier) {
        deps.worldQueues.add(1) {
            if (carriers[boss] !== carrier || !boss.isSlotAssigned) return@add
            for (player in OcellusArena.quadrantPlayers(boss, deps.playerList)) {
                if (inVoid(boss, carrier.style, player.coords)) {
                    val damage = deps.random.of(VOID_DAMAGE)
                    player.queueHit(boss, 1, HitType.Typeless, damage, deps.playerHitModifier)
                }
            }
            burn(boss, carrier)
        }
    }

    private fun inVoid(boss: Npc, style: Style, tile: CoordGrid): Boolean {
        val near =
            tile.x in boss.coords.x - RING..boss.coords.x + boss.size - 1 + RING &&
                tile.z in boss.coords.z - RING..boss.coords.z + boss.size - 1 + RING
        return when (style) {
            Style.Ranged -> near
            Style.Melee -> !near
        }
    }

    private fun loop(boss: Npc, carrier: Carrier) {
        deps.worldQueues.add(1) {
            if (carriers[boss] !== carrier) return@add
            if (!boss.isSlotAssigned || !carrier.npc.isSlotAssigned) {
                carriers.remove(boss)
                remove(carrier)
                return@add
            }
            carrier.npc.spotanim(spot(carrier, Phase.Loop))
            deps.worldQueues.add(LOOP_GAP - 1) { loop(boss, carrier) }
        }
    }

    private fun end(boss: Npc) {
        val carrier = carriers.remove(boss) ?: return
        if (!carrier.npc.isSlotAssigned) return
        carrier.npc.spotanim(spot(carrier, Phase.End))
        deps.worldQueues.add(END_TICKS) { remove(carrier) }
    }

    private fun remove(carrier: Carrier) {
        if (carrier.npc.isSlotAssigned) deps.npcRepo.del(carrier.npc, Int.MAX_VALUE)
    }

    private fun spot(carrier: Carrier, phase: Phase): String {
        val spots = if (carrier.style == Style.Ranged) RANGED_SPOTS else MELEE_SPOTS
        return spots.getValue(phase)[carrier.quadrant]
    }

    private fun quadrant(boss: Npc): Int {
        val middle = OcellusArena.middle(boss)
        val east = boss.coords.x > middle.x
        val north = boss.coords.z > middle.z
        return when {
            !east && !north -> 0
            east && !north -> 3
            east -> 2
            else -> 1
        }
    }

    companion object {
        const val START = "ocellus.deflect_start"
        const val END = "ocellus.deflect_end"

        private const val CARRIER = "npc.tfa_invisible_npc"
        private const val LOOP_GAP = 3
        private const val END_TICKS = 3
        private const val RING = 1

        private val RANGED_SPOTS =
            mapOf(
                Phase.Start to
                    listOf(
                        "spotanim.vfx_ocellus_deflect_arena_range_start",
                        "spotanim.vfx_ocellus_deflect_arena_range_start_90",
                        "spotanim.vfx_ocellus_deflect_arena_range_start_180",
                        "spotanim.vfx_ocellus_deflect_arena_range_start_270",
                    ),
                Phase.Loop to
                    listOf(
                        "spotanim.vfx_ocellus_deflect_arena_range_loop",
                        "spotanim.vfx_ocellus_deflect_arena_range_loop_90",
                        "spotanim.vfx_ocellus_deflect_arena_range_loop_180",
                        "spotanim.vfx_ocellus_deflect_arena_range_loop_270",
                    ),
                Phase.End to
                    listOf(
                        "spotanim.vfx_ocellus_deflect_arena_range_end",
                        "spotanim.vfx_ocellus_deflect_arena_range_end_90",
                        "spotanim.vfx_ocellus_deflect_arena_range_end_180",
                        "spotanim.vfx_ocellus_deflect_arena_range_end_270",
                    ),
            )

        private val MELEE_SPOTS =
            mapOf(
                Phase.Start to
                    listOf(
                        "spotanim.vfx_ocellus_deflect_arena_melee_start",
                        "spotanim.vfx_ocellus_deflect_arena_melee_start_90",
                        "spotanim.vfx_ocellus_deflect_arena_melee_start_180",
                        "spotanim.vfx_ocellus_deflect_arena_melee_start_270",
                    ),
                Phase.Loop to
                    listOf(
                        "spotanim.vfx_ocellus_deflect_arena_melee_loop",
                        "spotanim.vfx_ocellus_deflect_arena_melee_loop_90",
                        "spotanim.vfx_ocellus_deflect_arena_melee_loop_180",
                        "spotanim.vfx_ocellus_deflect_arena_melee_loop_270",
                    ),
                Phase.End to
                    listOf(
                        "spotanim.vfx_ocellus_deflect_arena_melee_end",
                        "spotanim.vfx_ocellus_deflect_arena_melee_end_90",
                        "spotanim.vfx_ocellus_deflect_arena_melee_end_180",
                        "spotanim.vfx_ocellus_deflect_arena_melee_end_270",
                    ),
            )

        // Guides: void on the floor hits for 6-7 a tick.
        private val VOID_DAMAGE = 6..7
    }
}
