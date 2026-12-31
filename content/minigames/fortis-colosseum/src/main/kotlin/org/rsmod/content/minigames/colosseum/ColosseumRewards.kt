package org.rsmod.content.minigames.colosseum

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import kotlin.random.Random
import org.rsmod.api.attr.AttributeKey
import org.rsmod.api.invtx.invAdd
import org.rsmod.api.invtx.invClear
import org.rsmod.api.invtx.invMoveAll
import org.rsmod.api.player.stopInvTransmit
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.Inventory
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocShape

internal class ItemStack(val item: String, val amount: Int)

private val FANATIC_PIECES_KEY = AttributeKey<MutableList<Int>>(persistenceKey = "colosseum_fanatic")

@Singleton
internal class ColosseumRewards
@Inject
constructor(private val locRepo: LocRepository, private val runs: ColosseumRuns) {
    fun rewards(player: Player): Inventory = player.invMap.getOrPut(REWARDS_INV)

    fun future(player: Player): Inventory = player.invMap.getOrPut(FUTURE_INV)

    fun previous(player: Player): Inventory = player.invMap.getOrPut(PREVIOUS_INV)

    fun start(run: ColosseumRun) {
        val player = runs.playerOf(run) ?: return
        clearAll(player)
        setFuture(player, roll(1, player, run.random))
        run.glory = 0
        player.colosseumCurrentGlory = 0
    }

    fun setFuture(player: Player, items: List<ItemStack>) {
        val future = future(player)
        player.invClear(future)
        for (stack in items) player.invAdd(future, stack.item, stack.amount, strict = false)
    }

    fun roll(wave: Int, player: Player, random: Random): List<ItemStack> {
        if (wave <= 1) return listOf(ItemStack(SPLINTERS, 80))
        val table = ColosseumLootTables.TABLES.getValue(minOf(wave, Colosseum.FINAL_WAVE))
        var pick = random.nextInt(table.sumOf { it.weight })
        val entry = table.first {
            pick -= it.weight
            pick < 0
        }
        val amount =
            if (entry.min == entry.max) entry.min else random.nextInt(entry.min, entry.max + 1)
        val item = entry.item ?: fanaticPiece(player, random)
        val items = mutableListOf(ItemStack(item, amount))
        if (wave >= Colosseum.FINAL_WAVE) items += ItemStack(QUIVER, 1)
        return items
    }

    private fun fanaticPiece(player: Player, random: Random): String {
        val had = player.attr[FANATIC_PIECES_KEY] ?: mutableListOf(0, 0, 0)
        val fewest = had.min()
        return FANATIC_PIECES[had.indices.filter { had[it] == fewest }.random(random)]
    }

    private fun received(player: Player, earned: Inventory) {
        val had = (player.attr[FANATIC_PIECES_KEY] ?: mutableListOf(0, 0, 0)).toMutableList()
        for (obj in earned.objs.filterNotNull()) {
            val index = FANATIC_IDS.indexOf(obj.id)
            if (index >= 0) had[index] = had[index] + 1
        }
        player.attr[FANATIC_PIECES_KEY] = had
    }

    fun valueOf(inv: Inventory): Long =
        inv.objs.filterNotNull().sumOf { obj ->
            (ServerCacheManager.getItem(obj.id)?.cost ?: 0).toLong() * obj.count
        }

    fun waveCompleted(run: ColosseumRun) {
        val player = runs.playerOf(run) ?: return
        val wave = run.wave
        val future = future(player)
        val previous = previous(player)
        received(player, future)
        player.invClear(previous)
        for (obj in future.objs.filterNotNull()) {
            player.invAdd(previous, obj.id, obj.count, strict = false)
        }
        player.invMoveAll(future, rewards(player))
        if (wave < Colosseum.FINAL_WAVE) {
            setFuture(player, roll(wave + 1, player, run.random))
        } else {
            player.invClear(future)
        }
        if (wave >= Colosseum.FINAL_WAVE && run.random.nextInt(PET_CHANCE) == 0) {
            player.invAdd(rewards(player), PET, 1, strict = false)
        }
        run.glory += gloryFor(run, wave)
        player.colosseumCurrentGlory = run.glory
    }

    fun gloryFor(run: ColosseumRun, wave: Int): Int {
        val time = maxOf(0, (GLORY_TIME_START - run.waveTicks) * wave)
        return GLORY_COMPLETION * wave +
            (if (run.hitByEnemy) 0 else GLORY_NO_DAMAGE * wave) +
            run.modifiers.gloryPerWave() +
            time - (time % 2)
    }

    fun keepGlory(run: ColosseumRun) {
        val player = runs.playerOf(run) ?: return
        if (run.glory > player.colosseumGlory) {
            player.colosseumGlory = run.glory
        }
    }

    fun lost(run: ColosseumRun) {
        val player = runs.playerOf(run) ?: return
        clearAll(player)
    }

    fun stopTransmit(player: Player) {
        for (inv in listOf(rewards(player), future(player), previous(player))) {
            player.stopInvTransmit(inv)
        }
    }

    private fun clearAll(player: Player) {
        player.invClear(rewards(player))
        player.invClear(future(player))
        player.invClear(previous(player))
    }

    fun finishRun(run: ColosseumRun) {
        if (run.stage == RunStage.ENDED || run.stage == RunStage.FINISHED) return
        run.stage = RunStage.FINISHED
        keepGlory(run)
        bringOutChest(run)
        run.minimus?.let { runs.remove(it) }
        run.minimus =
            runs.spawn(
                run,
                ColosseumNpcs.MINIMUS_ARENA,
                run.tile(Colosseum.MINIMUS_BY_CHEST),
                pinned = true,
            )
    }

    private fun bringOutChest(run: ColosseumRun) {
        val chest =
            locRepo.add(
                run.tile(Colosseum.CHEST),
                "loc.colosseum_reward",
                Int.MAX_VALUE,
                LocAngle.North,
                LocShape.CentrepieceStraight,
            )
        run.chest = chest
        run.cleanup += { removeChest(run) }
    }

    fun removeChest(run: ColosseumRun) {
        run.chest?.let { locRepo.del(it, 0) }
        run.chest = null
        runs.playerOf(run)?.colosseumLootOpened = false
    }

    fun slotOf(player: Player, index: Int): Int? = ColosseumChest.slotOf(rewards(player), index)

    fun take(player: Player, slot: Int, count: Int, into: Inventory, bank: Boolean): Int =
        ColosseumChest.take(player, rewards(player), slot, count, into, bank)

    fun takeAll(player: Player, into: Inventory, bank: Boolean): Int =
        ColosseumChest.takeAll(player, rewards(player), into, bank)

    fun discard(player: Player) {
        player.invClear(rewards(player))
    }

    private companion object {
        const val REWARDS_INV = "inv.colosseum_rewards"
        const val FUTURE_INV = "inv.colosseum_rewards_future"
        const val PREVIOUS_INV = "inv.colosseum_rewards_previous"
        const val SPLINTERS = "obj.sunfiresplinter"
        const val QUIVER = "obj.dizanas_quiver_uncharged"
        const val PET = "obj.solhereditpet"
        const val PET_CHANCE = 200
        const val GLORY_COMPLETION = 100
        const val GLORY_NO_DAMAGE = 100
        const val GLORY_TIME_START = 500
        val FANATIC_PIECES = listOf("obj.sunfire_helm", "obj.sunfire_body", "obj.sunfire_legs")
        val FANATIC_IDS by lazy { FANATIC_PIECES.map { it.asRSCM(RSCMType.OBJ) } }
    }
}
