package org.rsmod.content.raids.tfa.raid

import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.instances.timer.formatInstanceKillTime
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.vars.intVarp
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Player

private var Player.guardianBest by intVarp("varp.tfa_pb_guardian")
private var Player.borkBest by intVarp("varp.tfa_pb_bork")
private var Player.ezekielBest by intVarp("varp.tfa_pb_ezekiel")
private var Player.moiaBest by intVarp("varp.tfa_pb_moia")
private var Player.dreadnothBest by intVarp("varp.tfa_pb_dreadnoth")
private var Player.xarthBest by intVarp("varp.tfa_pb_xarth")
private var Player.ocellusBest by intVarp("varp.tfa_pb_ocellus")
private var Player.raidBest by intVarp("varp.tfa_pb_raid")
private var Player.completions by intVarp("varp.total_completed_thefracturedarchive")

/** The messages at the end of each challenge, and at the end of the raid. */
@Singleton
class TfaClearTimes @Inject constructor(private val raids: TfaRaids, private val clock: MapClock) {
    internal fun challenge(players: List<Player>, room: TfaRoom, ticks: Int) {
        for (player in players) {
            val total = raids.of(player)?.let { clock.cycle - it.startedAt } ?: ticks
            val previous = player.best(room)
            val newBest = previous == 0 || ticks < previous
            if (newBest) player.setBest(room, ticks)
            val best =
                if (newBest) " (new personal best)"
                else ". Personal best: ${player.time(previous)}"
            player.mes(
                "Challenge complete: ${room.title}. Duration: ${player.red(ticks)}. " +
                    "Total: ${player.time(total)}$best"
            )
            if (room == TfaRoom.Ocellus) raidComplete(player, total)
        }
    }

    private fun raidComplete(player: Player, total: Int) {
        val previous = player.raidBest
        val newBest = previous == 0 || total < previous
        if (newBest) player.raidBest = total
        val best =
            if (newBest) " (new personal best)" else ". Personal best: ${player.time(previous)}"
        player.completions++
        player.mes("The Fractured Archive: Total completion time: ${player.red(total)}$best")
        player.mes("Your completed Fractured Archive count is: <col=ef1020>${player.completions}</col>.")
    }

    private fun Player.time(ticks: Int): String =
        formatInstanceKillTime(ticks, vars["varbit.option_precise_timing"] != 0)

    private fun Player.red(ticks: Int): String = "<col=ef1020>${time(ticks)}</col>"

    private val TfaRoom.title: String
        get() = if (this == TfaRoom.Guardian) "Archive Guardian" else name

    private fun Player.best(room: TfaRoom): Int =
        when (room) {
            TfaRoom.Guardian -> guardianBest
            TfaRoom.Bork -> borkBest
            TfaRoom.Ezekiel -> ezekielBest
            TfaRoom.Moia -> moiaBest
            TfaRoom.Dreadnoth -> dreadnothBest
            TfaRoom.Xarth -> xarthBest
            TfaRoom.Ocellus -> ocellusBest
            else -> 0
        }

    private fun Player.setBest(room: TfaRoom, ticks: Int) {
        when (room) {
            TfaRoom.Guardian -> guardianBest = ticks
            TfaRoom.Bork -> borkBest = ticks
            TfaRoom.Ezekiel -> ezekielBest = ticks
            TfaRoom.Moia -> moiaBest = ticks
            TfaRoom.Dreadnoth -> dreadnothBest = ticks
            TfaRoom.Xarth -> xarthBest = ticks
            TfaRoom.Ocellus -> ocellusBest = ticks
            else -> Unit
        }
    }
}
