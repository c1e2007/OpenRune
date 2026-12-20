package org.rsmod.content.skills.sailing.scripts

import jakarta.inject.Inject
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.statAdvance
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onPlayerLogout
import org.rsmod.api.stats.xpmod.XpModifiers
import org.rsmod.content.skills.sailing.Boat
import org.rsmod.content.skills.sailing.SailingBoats
import org.rsmod.content.skills.sailing.WindCatcher
import org.rsmod.content.skills.sailing.trawling.Shoals
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Player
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
            mes("The keg is empty. Fill it with 25 ales of an unlocked Sea Charting drink to activate its buff.")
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
        }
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
            chumActive.add(player)
            mes("You begin spreading chum ($rate fish/tick trawling rate while offcuts are available).")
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

        private const val KEG_EMPTY = "loc.sailing_keg_empty"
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
