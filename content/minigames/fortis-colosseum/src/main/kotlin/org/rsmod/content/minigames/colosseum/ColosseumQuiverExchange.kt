package org.rsmod.content.minigames.colosseum

import jakarta.inject.Inject
import org.rsmod.api.invtx.invAdd
import org.rsmod.api.invtx.invDel
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.random.GameRandom
import org.rsmod.api.script.onOpNpcU
import org.rsmod.content.other.pets.PetRewards
import org.rsmod.game.entity.Player
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

internal class ColosseumQuiverExchange
@Inject
constructor(private val pets: PetRewards, private val random: GameRandom) : PluginScript() {
    override fun ScriptContext.startup() {
        onOpNpcU(ColosseumNpcs.MINIMUS_LOBBY) {
            when {
                it.objType.isType(QUIVER) -> startDialogue(it.npc) { offer() }
                OTHER_QUIVERS.any { other -> it.objType.isType(other) } ->
                    startDialogue(it.npc) {
                        chatNpc(
                            neutral,
                            "I'm afraid you can only offer spare uncharged versions of the quiver to me.",
                        )
                    }
                else -> mes("Nothing interesting happens.")
            }
        }
    }

    private suspend fun Dialogue.offer() {
        val hasPet = pets.owns(player, PET)
        if (hasPet) {
            chatPlayer(neutral, "I have a spare Dizana's quiver.")
            chatNpc(
                neutral,
                "Want to offer it for some sunfire splinters? Just be aware you won't get the " +
                    "quiver back if you do.",
            )
            val trade =
                choice2(
                    "Yes, trade it for 4,000 sunfire splinters.",
                    true,
                    "No, keep it.",
                    false,
                    title = "Trade Dizana's Quiver?",
                )
            if (!trade) return keep()
            if (!sure("Yes, exchange Dizana's quiver for 4,000 sunfire splinters.")) return keep()
            trade("You exchange Dizana's quiver for 4,000 sunfire splinters.")
            return
        }
        chatPlayer(neutral, "I have a spare Dizana's quiver (uncharged).")
        chatNpc(
            neutral,
            "You want to offer it for some Sunfire splinters? I could also try to convince Smol " +
                "Heredit to follow you.",
        )
        chatNpc(neutral, "But be aware, you will not get the quiver back.")
        val pick =
            choice3(
                "Yes, Trade it for 4,000 Sunfire Splinters",
                1,
                "Gamble for a Smol Heredit.",
                2,
                "No, keep it.",
                3,
                title = "Trade Dizana's Quiver?",
            )
        when (pick) {
            1 -> {
                if (!sure("Yes, exchange Dizana's quiver for 4,000 Sunfire splinters?")) return keep()
                trade("You exchange Dizana's Quiver for 4,000 Sunfire Splinters.")
            }
            2 -> {
                if (!sure("Yes, gamble for a Smol Heredit?")) return keep()
                gamble()
            }
            else -> keep()
        }
    }

    private suspend fun Dialogue.sure(yes: String): Boolean =
        choice2("No, keep Dizana's quiver.", false, yes, true, title = "Are you REALLY sure?")

    private suspend fun Dialogue.keep() {
        chatNpc(neutral, "Very well, ${player.colosseumRank}. Keep your trophy.")
    }

    private suspend fun Dialogue.trade(done: String) {
        when (QuiverTrade.splinters(player)) {
            QuiverTrade.Result.Traded -> mesbox(done)
            QuiverTrade.Result.NoRoom ->
                chatNpc(
                    neutral,
                    "It doesn't actually look like you have enough space to carry 4,000 Sunfire " +
                        "splinters. Come back when you have room.",
                )
            QuiverTrade.Result.NoQuiver -> Unit
        }
    }

    private suspend fun Dialogue.gamble() {
        if (pets.owns(player, PET)) return
        if (!QuiverTrade.takeQuiver(player)) return
        if (random.of(PET_CHANCE) != 0) {
            chatNpc(neutral, "He doesn't want to go with you. Sorry.")
            return
        }
        pets.give(player, PET)
        chatNpc(happy, "He seems to like you. Smol heredit is yours.")
    }

    private companion object {
        const val QUIVER = QuiverTrade.QUIVER
        const val PET = "obj.solhereditpet"
        const val PET_CHANCE = 200

        val OTHER_QUIVERS =
            listOf(
                "obj.dizanas_quiver_charged",
                "obj.dizanas_quiver_uncharged_trouver",
                "obj.dizanas_quiver_charged_trouver",
                "obj.dizanas_quiver_infinite",
                "obj.dizanas_quiver_infinite_trouver",
            )
    }
}

public object QuiverTrade {
    public enum class Result {
        Traded,
        NoRoom,
        NoQuiver,
    }

    public const val QUIVER: String = "obj.dizanas_quiver_uncharged"
    public const val SPLINTERS: String = "obj.sunfiresplinter"
    public const val SPLINTER_COUNT: Int = 4000

    public fun splinters(player: Player): Result {
        if (QUIVER !in player.inv) return Result.NoQuiver
        if (player.inv.count(SPLINTERS).toLong() + SPLINTER_COUNT > Int.MAX_VALUE) {
            return Result.NoRoom
        }
        if (!takeQuiver(player)) return Result.NoQuiver
        if (player.invAdd(player.inv, SPLINTERS, SPLINTER_COUNT).failure) {
            player.invAdd(player.inv, QUIVER, 1, strict = false)
            return Result.NoRoom
        }
        return Result.Traded
    }

    public fun takeQuiver(player: Player): Boolean = player.invDel(player.inv, QUIVER, 1).success
}
