package org.rsmod.content.other.special.weapons.scripts.charge

import jakarta.inject.Inject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.obj.charges.ObjChargeManager
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.isType

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class ObligatorChargingTest {
    class Deps @Inject constructor(val charges: ObjChargeManager, val objRepo: ObjRepository)

    private fun GameTestScope.stock(shards: Int, runes: Int) {
        player.clearInv()
        player.inv[0] = InvObj("obj.obligator_uncharged")
        player.inv[1] = InvObj("obj.ascension_shards", shards)
        player.inv[2] = InvObj("obj.naturerune", runes)
        player.inv[3] = InvObj("obj.deathrune", runes)
    }

    private fun GameTestScope.charge(deps: Deps, shards: Int) {
        val script = ObligatorCharging(deps.charges, deps.objRepo)
        player.withProtectedAccess { with(script) { applyCharge(inv, 0, shards) } }
    }

    private fun GameTestScope.uncharge(deps: Deps) {
        val script = ObligatorCharging(deps.charges, deps.objRepo)
        player.withProtectedAccess { with(script) { applyUncharge(inv, 0) } }
    }

    private fun GameTestScope.total(obj: String) = player.inv.count(obj)

    @Test
    fun GameTestState.`charging then uncharging returns every material`() =
        runInjectedGameTest(Deps::class) { deps ->
            stock(shards = 3, runes = 200)
            charge(deps, 2)
            assert(player.inv[0]!!.isType("obj.obligator"))
            assert(total("obj.ascension_shards") == 1)
            assert(total("obj.naturerune") == 80)
            assert(total("obj.deathrune") == 80)

            uncharge(deps)
            assert(player.inv[0]!!.isType("obj.obligator_uncharged"))
            assert(total("obj.ascension_shards") == 3)
            assert(total("obj.naturerune") == 200)
            assert(total("obj.deathrune") == 200)
        }

    @Test
    fun GameTestState.`charging more than the runes cover takes nothing`() =
        runInjectedGameTest(Deps::class) { deps ->
            stock(shards = 3, runes = 100)
            charge(deps, 2)
            assert(player.inv[0]!!.isType("obj.obligator_uncharged"))
            assert(total("obj.ascension_shards") == 3)
            assert(total("obj.naturerune") == 100)
            assert(total("obj.deathrune") == 100)
        }

    @Test
    fun GameTestState.`uncharging twice refunds once`() =
        runInjectedGameTest(Deps::class) { deps ->
            stock(shards = 1, runes = 60)
            charge(deps, 1)
            uncharge(deps)
            uncharge(deps)
            assert(total("obj.ascension_shards") == 1)
            assert(total("obj.naturerune") == 60)
        }
}
