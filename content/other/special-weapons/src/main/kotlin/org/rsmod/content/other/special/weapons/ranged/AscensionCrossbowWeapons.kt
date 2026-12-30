package org.rsmod.content.other.special.weapons.ranged

import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.combat.commons.CombatAttack
import org.rsmod.api.combat.manager.RangedAmmoManager
import org.rsmod.api.config.refs.params
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.quiver
import org.rsmod.api.weapons.RangedWeapon
import org.rsmod.api.weapons.WeaponAttackManager
import org.rsmod.api.weapons.WeaponMap
import org.rsmod.api.weapons.WeaponRepository
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.PathingEntity
import org.rsmod.game.entity.Player
import org.rsmod.game.type.getInvObj
import org.rsmod.game.type.getOrNull

class AscensionCrossbowWeapons @Inject constructor(private val ammunition: RangedAmmoManager) :
    WeaponMap {
    override fun WeaponRepository.register(manager: WeaponAttackManager) {
        register("obj.ascension_crossbows", AscensionCrossbows(manager, ammunition))
    }

    private class AscensionCrossbows(
        private val manager: WeaponAttackManager,
        private val ammunition: RangedAmmoManager,
    ) : RangedWeapon {
        override suspend fun ProtectedAccess.attack(
            target: Npc,
            attack: CombatAttack.Ranged,
        ): Boolean {
            shoot(target, attack)
            return true
        }

        override suspend fun ProtectedAccess.attack(
            target: Player,
            attack: CombatAttack.Ranged,
        ): Boolean {
            shoot(target, attack)
            return true
        }

        private fun ProtectedAccess.shoot(target: PathingEntity, attack: CombatAttack.Ranged) {
            val crossbows = getInvObj(attack.weapon)
            val bolts = getOrNull(player.quiver)
            if (!ammunition.attemptAmmoUsage(player, crossbows, bolts)) {
                manager.stopCombat(this)
                return
            }
            val travel = bolts?.paramOrNull(params.proj_travel)
            if (travel == null) {
                manager.stopCombat(this)
                mes("You are unable to fire your ammunition.")
                return
            }

            val left = vars[SIDE] == 1
            vars[SIDE] = if (left) 0 else 1
            anim(if (left) LEFT_ANIM else RIGHT_ANIM)
            soundSynth(SHOOT_SYNTH)

            val travelName = RSCM.getReverseMapping(RSCMType.SPOTANIM, travel.id)
            val projanim = if (left) LEFT_PROJANIM else RIGHT_PROJANIM
            val proj = manager.spawnProjectile(this, target, travelName, projanim)
            val (serverDelay, clientDelay) = proj.durations

            val damage =
                manager.rollRangedDamage(this, target, attack, clientDelay = clientDelay)
            manager.giveCombatXp(this, target, attack, damage)
            manager.queueRangedHit(this, target, bolts, damage, clientDelay, serverDelay)
            ammunition.useQuiverAmmo(player, bolts, target.coords, dropDelay = serverDelay)
            manager.continueCombat(this, target)
        }
    }

    private companion object {
        const val SIDE = "varbit.ascension_crossbow_side"
        const val RIGHT_ANIM = "seq.tfa_human_ascension_crossbow_fire_right_pvn"
        const val LEFT_ANIM = "seq.tfa_human_ascension_crossbow_fire_left_pvn"
        const val RIGHT_PROJANIM = "projanim.ascension_bolt_right"
        const val LEFT_PROJANIM = "projanim.ascension_bolt_left"
        const val SHOOT_SYNTH = "synth.tfa_ascension_crossbow_proj_01"
    }
}
