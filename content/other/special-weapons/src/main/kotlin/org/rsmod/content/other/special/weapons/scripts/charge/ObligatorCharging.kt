package org.rsmod.content.other.special.weapons.scripts.charge

import jakarta.inject.Inject
import kotlin.math.min
import org.rsmod.api.obj.charges.ObjChargeManager
import org.rsmod.api.obj.charges.ObjChargeManager.Companion.isFailure
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.righthand
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.script.onOpHeld3
import org.rsmod.api.script.onOpHeld4
import org.rsmod.api.script.onOpHeld5
import org.rsmod.api.script.onOpHeldU
import org.rsmod.api.script.onOpWorn2
import org.rsmod.api.utils.format.formatAmount
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.Inventory
import org.rsmod.game.inv.isType
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/** One ascension shard with 60 nature and 60 death runes buys 30 Obligator charges. */
class ObligatorCharging
@Inject
constructor(private val charges: ObjChargeManager, private val objRepo: ObjRepository) :
    PluginScript() {
    override fun ScriptContext.startup() {
        onOpHeld4(UNCHARGED) { charge(it.inventory, it.slot) }
        onOpHeld3(CHARGED) { check(it.inventory[it.slot]) }
        onOpHeld4(CHARGED) { charge(it.inventory, it.slot) }
        onOpHeld5(CHARGED) { uncharge(it.inventory, it.slot) }
        onOpWorn2(CHARGED) { check(player.righthand) }
        for (staff in listOf(CHARGED, UNCHARGED)) {
            onOpHeldU(staff, SHARD) { charge(inv, it.firstSlot) }
        }
    }

    private fun current(obj: InvObj?): Int =
        if (obj != null && obj.isType(CHARGED)) charges.getCharges(obj, VAROBJ) else 0

    private fun ProtectedAccess.check(obj: InvObj?) {
        mes("Your Obligator has ${current(obj).formatAmount} charges.")
    }

    private fun ProtectedAccess.affordableShards(): Int =
        minOf(
            invTotal(inv, SHARD),
            invTotal(inv, NATURE) / RUNES_PER_SHARD,
            invTotal(inv, DEATH) / RUNES_PER_SHARD,
        )

    private fun isObligator(obj: InvObj?): Boolean =
        obj != null && (obj.isType(CHARGED) || obj.isType(UNCHARGED))

    private suspend fun ProtectedAccess.charge(inventory: Inventory, slot: Int) {
        if (!isObligator(inventory[slot])) {
            return
        }
        val affordable = affordableShards()
        if (affordable == 0) {
            mesbox(
                "You need an ascension shard, 60 nature runes and 60 death runes " +
                    "to charge the Obligator."
            )
            return
        }
        val max = min(affordable, (MAX_CHARGES - current(inventory[slot])) / CHARGES_PER_SHARD)
        if (max <= 0) {
            mes("Your Obligator is already fully charged.")
            return
        }
        val shards = min(countDialog("How many shards would you like to use? (0 - $max)"), max)
        applyCharge(inventory, slot, shards)
    }

    fun ProtectedAccess.applyCharge(inventory: Inventory, slot: Int, shards: Int) {
        val obj = inventory[slot]
        if (!isObligator(obj) || shards <= 0 || shards > affordableShards()) {
            return
        }
        val added = shards.toLong() * CHARGES_PER_SHARD
        if (current(obj) + added > MAX_CHARGES) {
            return
        }

        val taken = mutableListOf<Pair<String, Int>>()
        val costs =
            listOf(
                SHARD to shards,
                NATURE to shards * RUNES_PER_SHARD,
                DEATH to shards * RUNES_PER_SHARD,
            )
        for ((cost, amount) in costs) {
            if (invDel(inv, cost, amount).failure) {
                refund(taken)
                return
            }
            taken += cost to amount
        }

        val result = charges.addCharges(inventory, slot, added.toInt(), VAROBJ, MAX_CHARGES)
        if (result.isFailure()) {
            refund(taken)
            return
        }
        mes("Your Obligator now has ${result.total.formatAmount} charges.")
    }

    private fun ProtectedAccess.refund(items: List<Pair<String, Int>>) {
        for ((obj, amount) in items) {
            if (amount > 0) {
                invAddOrDrop(objRepo, obj, amount)
            }
        }
    }

    private suspend fun ProtectedAccess.uncharge(inventory: Inventory, slot: Int) {
        val obj = inventory[slot]
        if (obj == null || !obj.isType(CHARGED)) {
            return
        }
        val spare = current(obj) % CHARGES_PER_SHARD
        val title =
            if (spare == 0) {
                "Fully uncharge your Obligator?"
            } else {
                "$spare charges won't give back a shard. Uncharge?"
            }
        if (choice2("Okay, uncharge it.", true, "No.", false, title = title)) {
            applyUncharge(inventory, slot)
        }
    }

    fun ProtectedAccess.applyUncharge(inventory: Inventory, slot: Int) {
        val obj = inventory[slot]
        if (obj == null || !obj.isType(CHARGED)) {
            return
        }
        val removed = charges.removeAllCharges(inventory, slot, VAROBJ)
        val runes = removed / CHARGES_PER_SHARD.toDouble() * RUNES_PER_SHARD
        refund(
            listOf(
                SHARD to removed / CHARGES_PER_SHARD,
                NATURE to runes.toInt(),
                DEATH to runes.toInt(),
            )
        )
        mes("You uncharge your Obligator.")
    }

    private companion object {
        const val CHARGED = "obj.obligator"
        const val UNCHARGED = "obj.obligator_uncharged"
        const val SHARD = "obj.ascension_shards"
        const val NATURE = "obj.naturerune"
        const val DEATH = "obj.deathrune"
        const val VAROBJ = "varobj.charges_65535"
        const val CHARGES_PER_SHARD = 30
        const val RUNES_PER_SHARD = 60
        const val MAX_CHARGES = 20_000
    }
}
