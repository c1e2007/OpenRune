package org.rsmod.content.other.special.weapons.shield

import jakarta.inject.Inject
import org.rsmod.api.attr.AttributeKey
import org.rsmod.api.combat.commons.CombatAttack
import org.rsmod.api.combat.commons.CombatStance
import org.rsmod.api.combat.commons.styles.MeleeAttackStyle
import org.rsmod.api.combat.commons.types.MeleeAttackType
import org.rsmod.api.combat.manager.PlayerAttackManager
import org.rsmod.api.combat.weapon.styles.AttackStyles
import org.rsmod.api.combat.weapon.types.AttackTypes
import org.rsmod.api.player.bonus.WornBonuses
import org.rsmod.api.player.events.PlayerAttackEvents
import org.rsmod.api.player.events.PlayerHitEvents
import org.rsmod.api.player.lefthand
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.player.righthand
import org.rsmod.api.script.onEvent
import org.rsmod.api.script.onPlayerLogin
import org.rsmod.api.script.onPlayerSoftTimer
import org.rsmod.api.player.vars.enumVarp
import org.rsmod.api.player.vars.intVarBit
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Player
import org.rsmod.game.interact.InteractionNpc
import org.rsmod.game.inv.isType
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class RondacheScript
@Inject
constructor(
    private val manager: PlayerAttackManager,
    private val attackStyles: AttackStyles,
    private val attackTypes: AttackTypes,
    private val bonuses: WornBonuses,
    private val launcher: ProtectedAccessLauncher,
    private val mapClock: MapClock,
) : PluginScript() {
    override fun ScriptContext.startup() {
        onPlayerLogin { player.softTimer(TIMER, 1) }
        onPlayerSoftTimer(TIMER) { player.tickShield() }
        onEvent<PlayerAttackEvents.HitImpact> { player.shieldState()?.arm() }
        onEvent<PlayerHitEvents.Mitigate> { player.mitigate(this) }
        onEvent<PlayerHitEvents.ShieldSpecial> {
            val launched = launcher.launch(player) { slam() }
            if (!launched) {
                player.mes("You're busy right now.")
            }
        }
    }

    private val Player.stance by enumVarp<CombatStance>("varp.com_mode")

    private fun Player.wearing(): Boolean = lefthand?.isType(SHIELD) == true

    private fun Player.shieldState(): RondacheState? {
        if (!wearing()) {
            return null
        }
        return attr[STATE] ?: RondacheState().also { attr[STATE] = it }
    }

    private var Player.charges by intVarBit(CHARGES)

    private fun Player.gain(total: Int) {
        if (total != charges && total == RondacheState.MAX_CHARGES) {
            mes("Your rondache is fully charged.")
        }
        charges = total
    }

    private fun Player.mitigate(event: PlayerHitEvents.Mitigate) {
        val state = shieldState() ?: return
        val reduced = state.mitigation(event.hit.damage)
        event.hit.damage -= reduced
        gain(state.charge(charges, reduced, this@RondacheScript.mapClock.cycle))
    }

    private fun Player.tickShield() {
        val previous = attr[LAST_COORDS]
        attr[LAST_COORDS] = coords
        val teleported =
            previous != null &&
                (previous.level != coords.level || previous.chebyshevDistance(coords) > MAX_STEP)
        if (teleported) {
            charges = 0
        }
        val state = shieldState()
        if (state == null) {
            attr.remove(STATE)
            return
        }
        charges = state.decay(charges, this@RondacheScript.mapClock.cycle)
    }

    private fun ProtectedAccess.slam() {
        val state = player.shieldState() ?: return
        val charges = player.charges
        if (charges < RondacheState.SPECIAL_CHARGES) {
            mes("Your rondache needs ${RondacheState.SPECIAL_CHARGES} charges to do that.")
            return
        }
        val target = (player.interaction as? InteractionNpc)?.target
        if (target == null || !isWithinDistance(target, 1)) {
            mes("You need to be next to your target to do that.")
            return
        }
        val style = MeleeAttackStyle.from(attackStyles.get(player))
        val type = MeleeAttackType.from(attackTypes.get(player))
        val attack = CombatAttack.Melee(player.righthand, type, style, player.stance)

        player.charges = 0
        state.spend(this@RondacheScript.mapClock.cycle)
        anim("seq.tfa_human_rondache_special")
        spotanim("spotanim.vfx_tfa_rondache_special")
        soundSynth("synth.tfa_rondache_special_attack_01")

        val accurate =
            manager.rollMeleeAccuracy(
                source = player,
                target = target,
                attackType = MeleeAttackType.Crush,
                attackStyle = style,
                blockType = MeleeAttackType.Crush,
                multiplier =
                    RondacheState.accuracyMultiplier(
                        bonuses.calculate(player).offCrush,
                        charges,
                    ),
            )
        val damage = if (accurate) RondacheState.slamDamage(charges) else 0
        manager.giveCombatXp(player, target, attack, damage)
        manager.queueMeleeHit(player, target, damage, delay = 1)
    }

    private companion object {
        const val SHIELD = "obj.rondache"
        const val CHARGES = "varbit.rondache_charges"
        const val TIMER = "timer.rondache"
        const val MAX_STEP = 2
        val STATE = AttributeKey<RondacheState>(temp = true)
        val LAST_COORDS = AttributeKey<CoordGrid>(temp = true)
    }
}
