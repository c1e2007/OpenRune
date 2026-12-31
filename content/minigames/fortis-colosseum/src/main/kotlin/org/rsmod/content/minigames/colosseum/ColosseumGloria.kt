package org.rsmod.content.minigames.colosseum

import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.script.onOpNpc1
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

internal class ColosseumGloria : PluginScript() {
    override fun ScriptContext.startup() {
        onOpNpc1(GLORIA) { startDialogue(it.npc) { talk() } }
    }

    private suspend fun Dialogue.talk() {
        val rank = player.colosseumRank
        chatPlayer(happy, "Hello!")
        chatNpc(happy, "Hello there, $rank.")
        if (!player.colosseumGloriaMet) {
            introduce(rank)
            player.colosseumGloriaMet = true
            firstTopics()
            return
        }
        if (rank == GRAND_CHAMPION) {
            chatNpc(
                happy,
                "I was watching when you became Grand Champion of the Colosseum. It was truly " +
                    "something to behold.",
            )
        } else {
            chatNpc(happy, "I see you've been trying to conquer the Colosseum, eh?")
            chatPlayer(happy, "I have indeed, and I will become a champion!")
            chatNpc(happy, "That's it, positive thoughts.")
        }
        chatNpc(quiz, "What brings you over to me today?")
        chatPlayer(quiz, "I was wondering if we could talk about Glory?")
        chatNpc(happy, "But of course. What do you wish to know?")
        val topic =
            choice4(
                "How does Glory work?",
                1,
                "Are there any rewards?",
                2,
                "Do you know my Glory status?",
                3,
                "Actually, I'm good.",
                4,
            )
        when (topic) {
            1 -> howItWorks()
            2 -> {
                chatPlayer(quiz, "Tell me more about these rewards.")
                chatNpc(happy, "But of course! People all accross Varlamore will hear of your Glory.")
                rewards()
            }
            3 -> status()
            else -> chatPlayer(neutral, "Actually, I'm good.")
        }
    }

    private suspend fun Dialogue.introduce(rank: String) {
        if (rank == ROOKIE) {
            chatNpc(neutral, "I've not seen you round these parts before.")
            chatPlayer(neutral, "Well I'm still fairly new here.")
        } else {
            chatPlayer(quiz, "$rank?")
            chatNpc(happy, "You heard correct.")
        }
        chatNpc(happy, "The name's Gloria. Nice to meet you.")
        chatPlayer(
            happy,
            "You too. I'm ${player.displayName}. What are you doing hanging round the Colosseum?",
        )
        chatNpc(
            happy,
            "I've become quite fond of keeping an eye on the contenders and sharing news of their " +
                "progress to those around the city.",
        )
        chatNpc(neutral, "You see, inside the Colosseum you'll earn what's called Glory.")
        chatPlayer(quiz, "What's Glory?")
        chatNpc(
            happy,
            "Glory will improve your status and reputation around the city. You might even get " +
                "some rewards.",
        )
    }

    private suspend fun Dialogue.firstTopics() {
        val topic =
            choice4(
                "How does Glory work?",
                1,
                "Tell me more about these rewards.",
                2,
                "Do you know my Glory status?",
                3,
                "I'd better get going.",
                4,
            )
        when (topic) {
            1 -> howItWorks()
            2 -> {
                chatPlayer(quiz, "Tell me more about these rewards.")
                chatNpc(happy, "But of course! People all accross Varlamore will hear of your Glory.")
                rewards()
            }
            3 -> status()
            else -> chatPlayer(neutral, "I'd better get going.")
        }
    }

    private suspend fun Dialogue.howItWorks() {
        chatPlayer(quiz, "How does Glory work?")
        chatNpc(
            happy,
            "It's simple really, you get Glory from participating in the Colosseum! You'll get more " +
                "Glory the better you perform.",
        )
        chatNpc(
            neutral,
            "Performance is measured by a few things. For example, how many hits you take or how " +
                "quickly you complete the challenges.",
        )
        chatPlayer(quiz, "Sounds good to me. Have you earned any Glory yourself?")
        chatNpc(
            laugh,
            "Ha! No. But I do have this fancy armour which is pretty glorious! You may be lucky " +
                "enough to get some of your own from within the Colosseum.",
        )
        val next =
            choice3(
                "Are there any rewards?",
                1,
                "Do you know my Glory status?",
                2,
                "I'd better get going.",
                3,
            )
        when (next) {
            1 -> {
                chatPlayer(quiz, "Tell me more about these rewards.")
                chatNpc(happy, "But of course! People all accross Varlamore will hear of your Glory.")
                rewards()
            }
            2 -> status()
            else -> chatPlayer(neutral, "I'd better get going.")
        }
    }

    private suspend fun Dialogue.rewards() {
        chatNpc(happy, "You'll get a range of benefits depending on your status.")
        chatPlayer(quiz, "How do I improve my status?")
        chatNpc(
            neutral,
            "Earn more Glory of course. The more you earn, the better your standing in the city.",
        )
        chatNpc(neutral, "You can check your status on that board over there. I keep it up to date.")
        chatPlayer(quiz, "What exactly are the benefits?")
        chatNpc(neutral, "Well...")
        chatNpc(neutral, "Reaching Brawler status will give you access to the bank within the Colosseum.")
        chatNpc(
            neutral,
            "Reaching Challenger status will allow you to respawn in Civitas illa Fortis if you so " +
                "desire.",
        )
        chatNpc(
            neutral,
            "Reaching Gladiator status might persuade some of the more shady folk around the city " +
                "to give you more money for... Let's just say illicit valuables.",
        )
        chatNpc(
            neutral,
            "Reaching Hero status will allow you to travel to the Colosseum via the Ring of Dueling.",
        )
        chatNpc(
            neutral,
            "Reaching Champion status will grant you free herb patch protection just west of the city.",
        )
        chatNpc(
            happy,
            "And reaching Grand Champion status will unlock you the Fortis Salute emote.",
        )
        chatPlayer(quiz, "Do you know how much Glory I need for each status?")
        chatNpc(
            neutral,
            "You'll have to figure that out on your journey to becoming a Grand Champion.",
        )
        chatPlayer(neutral, "Fair enough.")
    }

    private suspend fun Dialogue.status() {
        val rank = player.colosseumRank
        chatPlayer(quiz, "Do you know my Glory status?")
        chatNpc(happy, "That I do, ${player.displayName}.")
        if (rank == ROOKIE) {
            chatNpc(neutral, "It seems as though you are still a Rookie to the people of Fortis.")
            chatNpc(happy, "You'll make a name of yourself in no time, ${player.displayName}.")
            chatPlayer(happy, "I'll do my very best.")
        } else {
            chatNpc(happy, "You are a $rank!")
            chatPlayer(happy, "Thanks!")
        }
        chatNpc(
            neutral,
            "You can check that board over there to see any details of your Glory. I try to update " +
                "it regularly.",
        )
    }

    private companion object {
        const val GLORIA = "npc.colosseum_glory"
        const val ROOKIE = "Rookie"
        const val GRAND_CHAMPION = "Grand Champion"
    }
}
