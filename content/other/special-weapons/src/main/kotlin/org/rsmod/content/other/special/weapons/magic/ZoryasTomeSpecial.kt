package org.rsmod.content.other.special.weapons.magic

import jakarta.inject.Inject
import kotlin.math.max
import org.rsmod.api.combat.commons.CombatAttack
import org.rsmod.api.combat.manager.CombatChargeManager
import org.rsmod.api.obj.charges.ObjChargeManager.Companion.isFailure
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.magicLvl
import org.rsmod.api.specials.SpecialAttackManager
import org.rsmod.api.specials.SpecialAttackMap
import org.rsmod.api.specials.SpecialAttackRepository
import org.rsmod.api.specials.combat.MagicSpecialAttack
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.PathingEntity
import org.rsmod.game.entity.Player

class ZoryasTomeSpecial @Inject constructor(private val charges: CombatChargeManager) :
    SpecialAttackMap {
    override fun SpecialAttackRepository.register(manager: SpecialAttackManager) {
        registerMagic("obj.zoryas_tome", Flow(manager, charges))
    }

    private class Flow(
        private val manager: SpecialAttackManager,
        private val charges: CombatChargeManager,
    ) : MagicSpecialAttack {
        override suspend fun ProtectedAccess.attack(
            target: Npc,
            attack: CombatAttack.Staff,
        ): Boolean = flow(target, attack)

        override suspend fun ProtectedAccess.attack(
            target: Player,
            attack: CombatAttack.Staff,
        ): Boolean = flow(target, attack)

        private fun ProtectedAccess.flow(
            target: PathingEntity,
            attack: CombatAttack.Staff,
        ): Boolean {
            val stacked = ZoryasFlow.stored(player) > 0
            if (charges.attemptDetractWeapon(player, PoweredStaffTypes.CHARGES_16_BIT).isFailure()) {
                manager.stopCombat(this)
                return false
            }

            manager.setNextAttackDelay(this, ZoryasFlow.SPECIAL_DELAY)
            anim("seq.tfa_human_zorya_tome_special_attack")
            spotanim("spotanim.vfx_zorya_tome_spec_spotanim")
            soundSynth("synth.tfa_zaryas_tome_book_special_attack_projectile_01")

            val projectile = "spotanim.vfx_zorya_tome_special_proj"
            val proj = manager.spawnProjectile(this, target, projectile, "projanim.zorya_tome")
            val (serverDelay, clientDelay) = proj.durations

            val accuracy = if (stacked) ZoryasFlow.STACKED_ACCURACY else ZoryasFlow.ACCURACY
            val accurate = manager.rollStaffAccuracy(this, target, attack.style, accuracy)
            var damage = 0
            if (accurate) {
                val base = max(1, player.magicLvl / 3 - 10)
                val boost = if (stacked) ZoryasFlow.STACKED_DAMAGE else ZoryasFlow.DAMAGE
                damage = manager.rollStaffMaxHit(this, target, base, boost)
                ZoryasFlow.store(this)
                target.spotanim("spotanim.vfx_zorya_tome_special_impact", clientDelay, 124)
            }
            manager.giveCombatXp(this, target, attack, damage)
            manager.queueMagicHit(this, target, damage, clientDelay, serverDelay)
            manager.continueCombat(this, target)
            return true
        }
    }
}
