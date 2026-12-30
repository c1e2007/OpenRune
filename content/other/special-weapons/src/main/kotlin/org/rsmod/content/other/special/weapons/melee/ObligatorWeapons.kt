package org.rsmod.content.other.special.weapons.melee

import jakarta.inject.Inject
import kotlin.math.max
import org.rsmod.api.combat.commons.CombatAttack
import org.rsmod.api.combat.commons.CombatStance
import org.rsmod.api.combat.manager.CombatChargeManager
import org.rsmod.api.config.refs.params
import org.rsmod.api.death.NpcAttackValidateHook
import org.rsmod.api.death.NpcAttackValidateResult
import org.rsmod.api.npc.isValidTarget
import org.rsmod.api.obj.charges.ObjChargeManager.Companion.isFailure
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.righthand
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.weapons.MeleeWeapon
import org.rsmod.api.weapons.WeaponAttackManager
import org.rsmod.api.weapons.WeaponMap
import org.rsmod.api.weapons.WeaponRepository
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.PathingEntity
import org.rsmod.game.entity.Player
import org.rsmod.game.interact.InteractionOp
import org.rsmod.game.inv.isType
import org.rsmod.map.CoordGrid
import org.rsmod.map.zone.ZoneKey

class ObligatorWeapons
@Inject
constructor(
    private val charges: CombatChargeManager,
    private val npcRepo: NpcRepository,
    private val attackValidateHooks: Set<NpcAttackValidateHook>,
) : WeaponMap {
    override fun WeaponRepository.register(manager: WeaponAttackManager) {
        val weapon = Obligator(manager, charges, npcRepo, attackValidateHooks)
        register(CHARGED, weapon)
        register("obj.obligator_uncharged", weapon)
    }

    private class Obligator(
        private val manager: WeaponAttackManager,
        private val charges: CombatChargeManager,
        private val npcRepo: NpcRepository,
        private val attackValidateHooks: Set<NpcAttackValidateHook>,
    ) : MeleeWeapon {
        override suspend fun ProtectedAccess.attack(
            target: Npc,
            attack: CombatAttack.Melee,
        ): Boolean {
            swing(target, attack)
            return true
        }

        override suspend fun ProtectedAccess.attack(
            target: Player,
            attack: CombatAttack.Melee,
        ): Boolean {
            swing(target, attack)
            return true
        }

        private fun ProtectedAccess.swing(target: PathingEntity, attack: CombatAttack.Melee) {
            if (attack.stance == CombatStance.Stance3) {
                smash(target, attack)
            } else {
                thrust(target, attack)
            }
            manager.continueCombat(this, target)
        }

        private fun ProtectedAccess.smash(target: PathingEntity, attack: CombatAttack.Melee) {
            manager.setNextAttackDelay(this, SMASH_DELAY)
            anim("seq.tfa_human_obligator_attack")
            soundSynth("synth.tfa_obligator_attack_prep_02", delay = 6)
            soundSynth("synth.tfa_obligator_attack_whoosh_01", delay = 30)
            val damage = manager.rollMeleeDamage(this, target, attack, 1.0, 1.0)
            manager.giveCombatXp(this, target, attack, damage)
            manager.queueMeleeHit(this, target, damage)
        }

        private fun ProtectedAccess.thrust(target: PathingEntity, attack: CombatAttack.Melee) {
            val charged =
                player.righthand?.isType(CHARGED) == true && spendCharge()
            anim("seq.tfa_human_obligator_multihit")
            spotanim(
                if (charged) {
                    "spotanim.vfx_obligator_charged_thrust_male"
                } else {
                    "spotanim.vfx_obligator_uncharged_thrust_male"
                }
            )
            soundSynth("synth.tfa_obligator_multihit_prep_01", delay = 11)
            soundSynth("synth.tfa_obligator_multihit_magic_stretch_01", delay = 26)
            soundSynth("synth.tfa_obligator_multihit_metal_impact_01", delay = 30)

            val reach = reachTiles(player.coords, target)
            val targets = mutableListOf(target)
            if (target is Npc && mapMultiway()) {
                targets += behind(target, reach)
            }
            for (hit in targets) {
                val damage = rollThrust(hit, attack, charged, reach)
                manager.giveCombatXp(this, hit, attack, damage)
                manager.queueMeleeHit(this, hit, damage)
            }
        }

        private fun ProtectedAccess.spendCharge(): Boolean {
            val result = charges.attemptDetractWeapon(player, CHARGE_VAROBJ)
            if (result.isFailure()) {
                return false
            }
            if (result.fullyUncharged) {
                mes("Your Obligator has run out of charges.")
            }
            return true
        }

        private fun ProtectedAccess.rollThrust(
            target: PathingEntity,
            attack: CombatAttack.Melee,
            charged: Boolean,
            reach: List<CoordGrid>,
        ): Int {
            val accurate =
                manager.rollMeleeAccuracy(
                    this,
                    target,
                    attack.type,
                    attack.style,
                    attack.type,
                    multiplier = 1.0,
                )
            if (!accurate) {
                return 0
            }
            val bonus = if (charged) sizeBonus(target, reach) else 1.0
            val maxHit =
                manager.calculateMeleeMaxHit(this, target, attack.type, attack.style, bonus)
            var damage = random.of(0, maxHit)
            val rolls = if (charged) damageRolls(target) else 1
            repeat(rolls - 1) { damage = max(damage, random.of(0, maxHit)) }
            return damage
        }

        private fun damageRolls(target: PathingEntity): Int {
            var rolls = 2
            if (target is Npc) {
                val crush = target.visType.param(params.defence_crush)
                if (target.visType.param(params.defence_stab) > crush) {
                    rolls++
                }
                if (target.visType.param(params.defence_slash) > crush) {
                    rolls++
                }
            }
            return rolls
        }

        private fun sizeBonus(target: PathingEntity, reach: List<CoordGrid>): Double =
            when (reach.count { target.occupies(it) }) {
                3 -> 1.4
                2 -> 1.2
                else -> 1.0
            }

        private fun PathingEntity.occupies(tile: CoordGrid): Boolean =
            tile.level == level &&
                tile.x >= coords.x &&
                tile.x < coords.x + size &&
                tile.z >= coords.z &&
                tile.z < coords.z + size

        private fun reachTiles(from: CoordGrid, target: PathingEntity): List<CoordGrid> {
            var dx = 0
            var dz = 0
            when {
                from.x < target.coords.x -> dx = 1
                from.x >= target.coords.x + target.size -> dx = -1
                from.z < target.coords.z -> dz = 1
                else -> dz = -1
            }
            return (1..REACH).map { from.translate(dx * it, dz * it) }
        }

        private fun ProtectedAccess.behind(primary: Npc, reach: List<CoordGrid>): List<Npc> =
            npcRepo
                .findAll(ZoneKey.from(player.coords), zoneRadius = 1)
                .filter { it != primary }
                .filter { it.isValidTarget() }
                .filter { it.visType.hasOp(InteractionOp.Op2.slot) }
                .filter { npc -> reach.any { npc.occupies(it) } }
                .filter { npc ->
                    attackValidateHooks.none {
                        it.validate(player, npc) is NpcAttackValidateResult.Deny
                    }
                }
                .toList()
                .sortedBy { player.coords.chebyshevDistance(it.coords) }
                .take(EXTRA_TARGETS)
    }

    private companion object {
        const val CHARGED = "obj.obligator"
        const val CHARGE_VAROBJ = "varobj.charges_65535"
        const val SMASH_DELAY = 3
        const val REACH = 3
        const val EXTRA_TARGETS = 2
    }
}
