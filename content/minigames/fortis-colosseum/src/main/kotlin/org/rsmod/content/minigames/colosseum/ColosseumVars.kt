package org.rsmod.content.minigames.colosseum

import org.rsmod.api.player.vars.boolVarBit
import org.rsmod.api.player.vars.intVarBit
import org.rsmod.api.player.vars.intVarp
import org.rsmod.game.entity.Player

internal var Player.colosseumIntro: Boolean by boolVarBit("varbit.colosseum_master_intro")
internal var Player.colosseumNoWarning: Boolean by boolVarBit("varbit.colosseum_entry_warning")
internal var Player.colosseumSelected: Int by intVarBit("varbit.colosseum_selected_modifier")
internal var Player.colosseumHighestWave: Int by intVarBit("varbit.colosseum_highest_wave")
internal var Player.colosseumSolFailures: Int by intVarBit("varbit.colosseum_sol_failures")
internal var Player.colosseumLootOpened: Boolean by boolVarBit("varbit.colosseum_loot_opened")
internal var Player.colosseumGloriaMet: Boolean by boolVarBit("varbit.colosseum_gloria_met")

internal var Player.colosseumGlory: Int by intVarp("varp.colosseum_glory")
internal var Player.colosseumCurrentGlory: Int by intVarp("varp.colosseum_current_glory")
internal var Player.colosseumWaveStart: Int by intVarp("varp.colosseum_wave_start_time")
internal var Player.colosseumWaveDamage: Int by intVarp("varp.colosseum_wave_damage_taken")
internal var Player.colosseumLastModifierGlory: Int by intVarp("varp.colosseum_last_modifier_glory")
internal var Player.colosseumWavesCompleted: Int by intVarp("varp.total_colosseum_waves_completed")

internal val Player.colosseumRank: String
    get() = Colosseum.rankFor(colosseumGlory)

private var Player.tierMantimayhem: Int by
    intVarBit("varbit.colosseum_modifier_mantimayhem_stacks_client")
private var Player.tierReentry: Int by intVarBit("varbit.colosseum_modifier_reentry_stacks_client")
private var Player.tierBees: Int by intVarBit("varbit.colosseum_modifier_toxicity_stacks_client")
private var Player.tierVolatility: Int by
    intVarBit("varbit.colosseum_modifier_volatility_stacks_client")
private var Player.tierBlasphemy: Int by
    intVarBit("varbit.colosseum_modifier_blasphemy_stacks_client")
private var Player.tierRelentless: Int by
    intVarBit("varbit.colosseum_modifier_relentless_stacks_client")
private var Player.tierDoom: Int by intVarBit("varbit.colosseum_modifier_doom_stacks_client")
private var Player.tierSolarflare: Int by
    intVarBit("varbit.colosseum_modifier_solarflare_stacks_client")
private var Player.tierMyopia: Int by intVarBit("varbit.colosseum_modifier_myopia_stacks_client")
private var Player.tierFrailty: Int by intVarBit("varbit.colosseum_modifier_frailty_stacks_client")

internal fun Player.setModifierTier(modifier: ColosseumModifier, tier: Int) {
    when (modifier) {
        ColosseumModifier.MANTIMAYHEM -> tierMantimayhem = tier
        ColosseumModifier.REENTRY -> tierReentry = tier
        ColosseumModifier.BEES -> tierBees = tier
        ColosseumModifier.VOLATILITY -> tierVolatility = tier
        ColosseumModifier.BLASPHEMY -> tierBlasphemy = tier
        ColosseumModifier.RELENTLESS -> tierRelentless = tier
        ColosseumModifier.DOOM -> tierDoom = tier
        ColosseumModifier.SOLARFLARE -> tierSolarflare = tier
        ColosseumModifier.MYOPIA -> tierMyopia = tier
        ColosseumModifier.FRAILTY -> tierFrailty = tier
        ColosseumModifier.QUARTET,
        ColosseumModifier.TOTEMIC,
        ColosseumModifier.DYNAMIC_DUO,
        ColosseumModifier.RED_FLAG -> Unit
    }
}

internal fun Player.clearModifierTiers() {
    for (modifier in ColosseumModifier.entries) {
        setModifierTier(modifier, 0)
    }
}
