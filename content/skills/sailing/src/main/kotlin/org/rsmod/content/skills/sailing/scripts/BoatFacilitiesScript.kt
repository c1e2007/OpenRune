package org.rsmod.content.skills.sailing.scripts

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.player.output.MiscOutput
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.statAdvance
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLocU
import org.rsmod.api.script.onPlayerLogout
import org.rsmod.api.stats.xpmod.XpModifiers
import org.rsmod.content.skills.sailing.Boat
import org.rsmod.content.skills.sailing.SailingBoats
import org.rsmod.content.skills.sailing.WindCatcher
import org.rsmod.content.skills.sailing.trawling.Shoals
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Player
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext
import kotlin.math.abs

public class BoatFacilitiesScript
@Inject
constructor(
    private val boats: SailingBoats,
    private val shoals: Shoals,
    private val clock: MapClock,
    private val xpMods: XpModifiers,
) : PluginScript() {
    private val extractorLastHarvest = HashMap<Player, Int>()
    private val chumActive = HashSet<Player>()

    override fun ScriptContext.startup() {
        onOpLoc1(KEG_EMPTY) {
            mes("The keg is empty. Use 25 of an unlocked Sea Charting drink on it to fill it.")
        }
        for ((drinkObj, kegLoc) in KEG_FILL_MAP) {
            onOpLocU(KEG_EMPTY, drinkObj) { fillKeg(it.loc, drinkObj, kegLoc) }
        }
        for ((loc, drink) in KEGS) {
            onOpLoc1(loc) { drinkFromKeg(drink) }
        }

        for (loc in EXTRACTOR_LOCS) {
            onOpLoc1(loc) { harvestCrystalExtractor() }
        }

        for (loc in CHUM_STATION_LOCS) {
            onOpLoc1(loc) { toggleChum(loc) }
        }

        onOpLoc1(FATHOM_STONE) { surveyShoal(pearl = false) }
        onOpLoc1(FATHOM_PEARL) { surveyShoal(pearl = true) }

        onPlayerLogout {
            extractorLastHarvest.remove(player)
            chumActive.remove(player)
            MiscOutput.hintArrowReset(player)
        }
    }

    private fun ProtectedAccess.fillKeg(loc: BoundLocInfo, drinkObj: String, kegLoc: String) {
        val boat = boats.boatAboard(player) ?: return
        val count = invTotal(inv, drinkObj)
        if (count < KEG_FILL_COUNT) {
            mes("You need $KEG_FILL_COUNT of that drink to fill the keg (you have $count).")
            return
        }
        invDel(inv, drinkObj, KEG_FILL_COUNT)
        val localX = loc.coords.x - boat.deckBase.x
        val localZ = loc.coords.z - boat.deckBase.z
        val newId = kegLoc.asRSCM(RSCMType.LOC)
        val existing = boat.entity.deckLocs.firstOrNull { it.x == localX && it.z == localZ && it.id == loc.id }
        if (existing != null) {
            boat.entity.setDeckLoc(existing.copy(id = newId))
        }
        val drink = KEGS[kegLoc]
        anim(HARVEST_SEQ)
        mes("You fill the keg with ${drink?.name ?: "ale"}.")
    }

    private fun ProtectedAccess.drinkFromKeg(drink: KegDrink) {
        anim(DRINK_SEQ)
        if (drink.sailingBoost > 0) {
            statAdd(SAILING, constant = drink.sailingBoost, percent = 0)
        }
        mes("You take a drink of ${drink.name} from the keg. ${drink.buffNote}")
    }

    private fun ProtectedAccess.harvestCrystalExtractor() {
        val boat = boats.boatAboard(player) ?: return
        val now = clock.cycle
        val last = extractorLastHarvest[player]
        if (last != null && now - last < EXTRACTOR_CYCLE_TICKS) {
            val remainingSecs = ((EXTRACTOR_CYCLE_TICKS - (now - last)) * 6) / 10
            mes("The crystal extractor is still charging ($remainingSecs seconds remaining).")
            return
        }
        extractorLastHarvest[player] = now
        anim(HARVEST_SEQ)
        player.statAdvance(SAILING, EXTRACTOR_XP * xpMods.get(player, SAILING))
        if (!inv.isFull()) {
            invAdd(inv, CRYSTAL_SHARD, 1)
        }
        val stored = WindCatcher.addCrystalMote(player, boat)
        if (stored) {
            mes("You harvest a crystal mote from the extractor and store it in your wind catcher.")
        } else {
            mes("You harvest a crystal mote from the crystal extractor.")
        }
    }

    private fun ProtectedAccess.toggleChum(loc: String) {
        val rate =
            when {
                "spreader" in loc -> 4
                "advanced" in loc -> 3
                else -> 2
            }
        if (chumActive.remove(player)) {
            mes("You stop spreading chum.")
        } else {
            if (invTotal(inv, FINE_FISH_OFFCUTS) < 1) {
                mes("You need fine fish offcuts in your inventory to spread chum.")
                return
            }
            invDel(inv, FINE_FISH_OFFCUTS, 1)
            chumActive.add(player)
            anim(HARVEST_SEQ)
            mes("You throw fine fish offcuts overboard and begin spreading chum ($rate fish/tick trawling rate).")
        }
    }

    private fun ProtectedAccess.surveyShoal(pearl: Boolean) {
        val boat = boats.boatAboard(player) ?: return
        val here = CoordGrid(boat.motion.tileX, boat.motion.tileZ, 0)
        val nearest = shoals.all.minByOrNull { it.distanceTo(here) }
        if (nearest == null) {
            mes("You sense no active fish shoals in these waters.")
            return
        }
        val target = nearest.npc?.coords ?: nearest.loc?.coords ?: nearest.route.stops.first()
        val direction = compassDirection(here, target)
        val distance = nearest.distanceTo(here)
        if (pearl) {
            val shoalNpc = nearest.npc
            if (shoalNpc != null && shoalNpc.isSlotAssigned) {
                MiscOutput.hintArrowNpc(player, shoalNpc.slotId)
            } else {
                MiscOutput.hintArrowTile(player, target, 0)
            }
            mes("The fathom pearl pulses: a shoal lies $direction, roughly $distance tiles away.")
        } else {
            mes("The fathom stone points $direction toward a nearby fish shoal.")
        }
    }

    private fun compassDirection(from: CoordGrid, to: CoordGrid): String {
        val dx = to.x - from.x
        val dz = to.z - from.z
        if (abs(dx) <= 2 && abs(dz) <= 2) return "right beneath you"
        val ns =
            when {
                dz > 2 -> "north"
                dz < -2 -> "south"
                else -> ""
            }
        val ew =
            when {
                dx > 2 -> "east"
                dx < -2 -> "west"
                else -> ""
            }
        return "$ns$ew"
    }

    private data class KegDrink(val name: String, val sailingBoost: Int, val buffNote: String)

    private companion object {
        private const val SAILING = "stat.sailing"
        private const val DRINK_SEQ = "seq.human_eat"
        private const val HARVEST_SEQ = "seq.human_pickuptable"
        private const val EXTRACTOR_CYCLE_TICKS = 100
        private const val EXTRACTOR_XP = 600.0
        private const val KEG_FILL_COUNT = 25
        private const val CRYSTAL_SHARD = "obj.prif_crystal_shard"
        private const val FINE_FISH_OFFCUTS = "obj.sailing_fine_fish_offcuts"

        private const val KEG_EMPTY = "loc.sailing_keg_empty"
        private val KEG_FILL_MAP: Map<String, String> =
            mapOf(
                "obj.grog" to "loc.sailing_keg_grog",
                "obj.cider" to "loc.sailing_keg_cider",
                "obj.kraken_ink_stout" to "loc.sailing_keg_kraken_ink_stout",
                "obj.perildance_bitter" to "loc.sailing_keg_perildance_bitter",
                "obj.trawlers_trust" to "loc.sailing_keg_trawlers_trust",
                "obj.horizons_lure" to "loc.sailing_keg_horizons_lure",
            )
        private val KEGS: Map<String, KegDrink> =
            mapOf(
                "loc.sailing_keg_grog" to KegDrink("Grog", 1, "It warms your crew."),
                "loc.sailing_keg_cider" to KegDrink("Cider", 1, "It refreshes your crew."),
                "loc.sailing_keg_whirlpool_surprise" to KegDrink("Whirlpool Surprise", 2, "Your crew feels energized."),
                "loc.sailing_keg_kraken_ink_stout" to KegDrink("Kraken Ink Stout", 2, "Random sea encounter rate is boosted by 4%."),
                "loc.sailing_keg_perildance_bitter" to KegDrink("Perildance Bitter", 2, "Your boat's cannons gain +1 max hit."),
                "loc.sailing_keg_trawlers_trust" to KegDrink("Trawler's Trust", 2, "Deep-sea trawling has a 5% extra fish chance."),
                "loc.sailing_keg_horizons_lure" to KegDrink("Horizon's Lure", 4, "All Sailing activities on this boat gain +2.5% XP."),
            )

        private val EXTRACTOR_LOCS: List<String> =
            listOf("loc.sailing_crystal_extractor_activated", "loc.sailing_crystal_extractor_deactivated")

        private val CHUM_STATION_LOCS: List<String> =
            listOf(
                "loc.chum_station_2x5a",
                "loc.chum_station_2x5b",
                "loc.chum_station_3x8a",
                "loc.chum_station_3x8b",
                "loc.chum_station_advanced_2x5a",
                "loc.chum_station_advanced_2x5b",
                "loc.chum_station_advanced_3x8a",
                "loc.chum_station_advanced_3x8b",
                "loc.chum_spreader_2x5a",
                "loc.chum_spreader_2x5b",
                "loc.chum_spreader_3x8a",
                "loc.chum_spreader_3x8b",
            )

        private const val FATHOM_STONE = "loc.sailing_fathom_stone"
        private const val FATHOM_PEARL = "loc.sailing_fathom_pearl"
    }
}
