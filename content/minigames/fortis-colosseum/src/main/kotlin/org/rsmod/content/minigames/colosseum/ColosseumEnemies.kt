package org.rsmod.content.minigames.colosseum

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.bosses.dsl.*
import org.rsmod.api.bosses.runtime.BossCombat
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.bosses.spec.BossSpec
import org.rsmod.api.bosses.spec.Effect
import org.rsmod.api.bosses.spec.ProjectileConfig
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

internal class ColosseumEnemies @Inject constructor(private val deps: BossDeps) : PluginScript() {
    override fun ScriptContext.startup() {
        for (spec in SPECS) {
            BossCombat.register(this, spec, deps)
            for (type in spec.npcTypes) {
                ServerCacheManager.getNpc(type.asRSCM(RSCMType.NPC))?.maxRange = ARENA_MAX_RANGE
            }
        }
    }

    private companion object {
        const val ARENA_MAX_RANGE = 40
        const val SPEED_WARBAND = 6
        const val SPEED_STANDARD = 5

        val BERSERKER =
            boss(ColosseumNpcs.BERSERKER) {
                stats(attackRate = SPEED_WARBAND)
                val swing =
                    ability("swing") {
                        anim("seq.npc_fremennik_warbander_melee_human_sword_stab")
                        hit {
                            damage(0..29).roll()
                            type(Melee)
                        }
                    }
                phase("combat") { weightedSelectorRandom { +random(swing, weight = 1) } }
            }

        val SEER =
            boss(ColosseumNpcs.SEER) {
                stats(attackRate = SPEED_WARBAND)
                val cast =
                    ability("cast") {
                        anim("seq.npc_fremennik_warbander_mage_zaros_vertical_casting_walkmerge")
                        projectile(
                            spotanim = "spotanim.fireblast_travel",
                            config = ProjectileConfig.fixed(43, 31, 10, 30, 10),
                            hit = Effect.Hit(damage = Roll(0..12), type = Magic),
                        )
                    }
                phase("combat") { weightedSelectorRandom { +random(cast, weight = 1) } }
            }

        val ARCHER =
            boss(ColosseumNpcs.ARCHER) {
                stats(attackRate = SPEED_WARBAND)
                val shoot =
                    ability("shoot") {
                        anim("seq.npc_fremennik_warbander_archer_att_colosseum")
                        projectile(
                            spotanim = "spotanim.iron_arrow_travel",
                            config = ProjectileConfig.fixed(41, 36, 10, 30, 10),
                            hit = Effect.Hit(damage = Roll(0..14), type = Ranged),
                        )
                    }
                phase("combat") { weightedSelectorRandom { +random(shoot, weight = 1) } }
            }

        val SHAMAN =
            boss(ColosseumNpcs.SHAMAN) {
                stats(attackRate = SPEED_STANDARD)
                val cast =
                    ability("cast") {
                        anim("seq.npc_serpent_mager_casting")
                        projectile(
                            spotanim = "spotanim.watersurge_travel",
                            config =
                                ProjectileConfig(
                                    startHeight = 43,
                                    endHeight = 36,
                                    startDelay = 67,
                                    stepMultiplier = 4,
                                ),
                            hit = Effect.Hit(damage = Roll(0..28), type = Magic),
                        )
                    }
                phase("combat") { weightedSelectorRandom { +random(cast, weight = 1) } }
            }

        val JAGUAR =
            boss(ColosseumNpcs.JAGUAR) {
                stats(attackRate = SPEED_STANDARD)
                val claws =
                    ability("claws") {
                        anim("seq.npc_jaguar_ranger_claws_attack")
                        hit {
                            damage(0..47).roll()
                            type(Melee)
                        }
                        hit {
                            damage(0..47).roll()
                            type(Melee)
                        }
                        hit {
                            damage(0..47).roll()
                            type(Melee)
                        }
                    }
                phase("combat") { weightedSelectorRandom { +random(claws, weight = 1) } }
            }

        val JAVELIN =
            boss(ColosseumNpcs.JAVELIN) {
                stats(attackRate = SPEED_STANDARD)
                val throwJavelin =
                    ability("throw") {
                        anim("seq.npc_colossi_javelin_01_range_attack")
                        projectile(
                            spotanim = "spotanim.npc_colossi_javelin_01_spearhead",
                            config =
                                ProjectileConfig(
                                    startHeight = 70,
                                    endHeight = 36,
                                    startDelay = 58,
                                    stepMultiplier = 3,
                                ),
                            hit = Effect.Hit(damage = Roll(0..48), type = Ranged),
                        )
                    }
                phase("combat") { weightedSelectorRandom { +random(throwJavelin, weight = 1) } }
            }

        val SHOCKWAVE =
            boss(ColosseumNpcs.SHOCKWAVE) {
                stats(attackRate = SPEED_STANDARD)
                val clap =
                    ability("clap") {
                        anim("seq.npc_colossi_shockwave_01_clapattack")
                        projectile(
                            spotanim = "spotanim.vfx_vardorvis_head_projectile_magic_01",
                            config =
                                ProjectileConfig(
                                    startHeight = 45,
                                    endHeight = 31,
                                    startDelay = 50,
                                    stepMultiplier = 5,
                                ),
                            hit = Effect.Hit(damage = Roll(0..56), type = Magic),
                        )
                    }
                phase("combat") { weightedSelectorRandom { +random(clap, weight = 1) } }
            }

        val MANTICORE =
            boss(ColosseumNpcs.MANTICORE) {
                stats(attackRate = 10)
                fun orb(style: String) =
                    when (style) {
                        "magic" -> Triple("spotanim.vfx_manticore_01_projectile_magic_01", Magic, 31)
                        "ranged" ->
                            Triple("spotanim.vfx_manticore_01_projectile_ranged_01", Ranged, 36)
                        else -> Triple("spotanim.vfx_manticore_01_projectile_melee_01", Melee, 31)
                    }
                fun volley(name: String, first: String, second: String) =
                    ability(name) {
                        anim("seq.npc_manticore_01_triple_charge")
                        wait(6)
                        anim("seq.npc_manticore_01_triple_throw")
                        for ((index, style) in listOf(first, second, "melee").withIndex()) {
                            val (spot, type, max) = orb(style)
                            projectile(
                                spotanim = spot,
                                config = ProjectileConfig.fixed(50, 31, 0, 30, 10),
                                hit = Effect.Hit(damage = Roll(0..max), type = type),
                            )
                            if (index < 2) wait(1)
                        }
                    }
                val mageFirst = volley("volley_mage_ranged_melee", "magic", "ranged")
                val rangeFirst = volley("volley_ranged_mage_melee", "ranged", "magic")
                phase("combat") {
                    weightedSelectorRandom {
                        +random(mageFirst, weight = 1)
                        +random(rangeFirst, weight = 1)
                    }
                }
            }

        fun minotaurSpec(npc: String) =
            boss(npc) {
                stats(attackRate = SPEED_STANDARD)
                val smash =
                    ability("smash") {
                        anim("seq.npc_minotaur_boss_attack_melee")
                        hit {
                            damage(0..74).roll()
                            type(Melee)
                            delay = 1
                        }
                    }
                phase("combat") { weightedSelectorRandom { +random(smash, weight = 1) } }
            }

        val SPECS: List<BossSpec> =
            listOf(
                BERSERKER,
                SEER,
                ARCHER,
                SHAMAN,
                JAGUAR,
                JAVELIN,
                SHOCKWAVE,
                MANTICORE,
                minotaurSpec(ColosseumNpcs.MINOTAUR),
                minotaurSpec(ColosseumNpcs.MINOTAUR_ROUTING),
            )
    }
}
