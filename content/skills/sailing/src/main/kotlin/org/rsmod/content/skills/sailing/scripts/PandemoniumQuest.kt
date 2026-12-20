package org.rsmod.content.skills.sailing.scripts

import jakarta.inject.Inject
import org.rsmod.api.player.output.MiscOutput
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.script.onOpNpc1
import org.rsmod.content.quest.manager.ItemRewardDisplay
import org.rsmod.content.quest.manager.QuestScript
import org.rsmod.content.quest.manager.rewards
import org.rsmod.content.skills.sailing.BoatType
import org.rsmod.content.skills.sailing.PlayerBoats
import org.rsmod.content.skills.sailing.SailingPorts
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.ScriptContext

public class PandemoniumQuest @Inject constructor() :
    QuestScript(
        questKey = QUEST_KEY,
        questVarp = "varp.sailing_intro",
        rewards =
            rewards {
                xp(SAILING, COMPLETION_XP)
                item(REPAIR_KIT, 2, label = "2 Boat repair kits")
                item(CAPTAINS_LOG, 1, label = "Captain's log")
                item(SAWMILL_COUPON, 25, label = "25 Sawmill coupons")
                extra("Access to the Sailing skill")
                extra("Your very own Raft")
                extra("Access to The Pandemonium")
            },
        completedQuestItemDisplay = ItemRewardDisplay(CAPTAINS_LOG, zoom = 260),
        questVarbit = "varbit.sailing_intro",
        completeJingle = "jingle.quest_complete_2",
    ) {

    override fun ScriptContext.init() {
        onOpNpc1(WILL_SARIM) { talkToWillOrAnne(it.npc, isWill = true) }
        onOpNpc1(ANNE_SARIM) { talkToWillOrAnne(it.npc, isWill = false) }
        onOpNpc1(RIBS_PANDEMONIUM) { talkToRibs(it.npc) }
    }

    private suspend fun ProtectedAccess.talkToWillOrAnne(npc: Npc, isWill: Boolean) {
        val current = quest.getQuestStage(player)
        when {
            current == STAGE_NOT_STARTED -> startQuestDialogue(npc, isWill)
            current < STAGE_WASHED_UP -> voyageAndBetrayalDialogue(npc)
            current == STAGE_CARGO_RUN -> deliverCargoDialogue(npc)
            current >= quest.maxSteps -> {
                startDialogue(npc) {
                    chatNpc(neutral, "Still sailing the seas, eh? Don't take it personally — business is business.")
                }
            }
            else -> {
                startDialogue(npc) {
                    chatNpc(neutral, "You've got your own boat to worry about now. Check in with Ribs on The Pandemonium.")
                }
            }
        }
    }

    private suspend fun ProtectedAccess.startQuestDialogue(npc: Npc, isWill: Boolean) {
        val speaker = if (isWill) "Will" else "Anne"
        val partner = if (isWill) "Anne" else "Will"
        startDialogue(npc) {
            chatNpc(happy, "Ahoy there! You look like someone who isn't afraid of a bit of sea spray.")
            chatPlayer(quiz, "Who are you two?")
            chatNpc(
                neutral,
                "I'm $speaker, and that's $partner. We've got a salvaging job just south of here in the Bay of Sarim, " +
                    "and we need an extra pair of hands on the helm.",
            )
            chatNpc(quiz, "What do you say? Fancy a quick voyage for a share of the haul?")
            val accepted = choice2("Sure, I'll help you out.", true, "Not right now.", false)
            if (!accepted) {
                chatPlayer(neutral, "Not right now, maybe later.")
                return@startDialogue
            }
            chatPlayer(happy, "Sure, I'll help you out!")
            quest.setQuestStage(access, STAGE_ACCEPTED)
            chatNpc(happy, "Brilliant! Talk to either of us again when you're ready to board and set sail.")
        }
    }

    private suspend fun ProtectedAccess.voyageAndBetrayalDialogue(npc: Npc) {
        startDialogue(npc) {
            chatNpc(quiz, "Ready to set sail for the shipwreck in the Bay of Sarim?")
            val ready = choice2("Let's set sail!", true, "Give me a moment.", false)
            if (!ready) {
                chatPlayer(neutral, "Give me a moment.")
                return@startDialogue
            }
            chatPlayer(happy, "Let's set sail!")
            mesbox("You board Will and Anne's ship, take the helm, and sail south through the Bay of Sarim to a sunken pirate wreck...")
            chatNpc(happy, "There she is! Drop the salvaging hook and let's see what we haul up!")
            mesbox("You lower the salvaging hook and reel up a gleaming medallion and a battered old cup.")
            chatNpc(laugh, "Ha! That medallion is worth a fortune! You can keep the old cup — we don't need extra weight on board!")
            anim(OVERBOARD_SEQ)
            mesbox("Anne shoves you overboard! You splash into the cold sea and drift southward until you wash up on a pirate island...")
            if (!inv.contains(OLD_CUP) && !inv.isFull()) {
                invAdd(inv, OLD_CUP, 1)
            }
            telejump(PANDEMONIUM_SHORE)
            setStageAndHint(access, STAGE_WASHED_UP)
            mes("You wash up on the shores of The Pandemonium. Speak to Ribs to find a way off the island.")
        }
    }

    private fun setStageAndHint(access: ProtectedAccess, stage: Int) {
        quest.setQuestStage(access, stage)
        MiscOutput.hintArrowTile(access.player, RIBS_TILE, 0)
    }

    private suspend fun ProtectedAccess.talkToRibs(npc: Npc) {
        MiscOutput.hintArrowReset(player)
        val current = quest.getQuestStage(player)
        when {
            current < STAGE_WASHED_UP -> {
                startDialogue(npc) {
                    chatNpc(neutral, "Welcome to The Pandemonium! If you're looking to get into sailing, talk to Will and Anne down at the Port Sarim docks.")
                }
            }
            current == STAGE_WASHED_UP -> acquireRaftDialogue(npc)
            current == STAGE_HAS_RAFT -> giveCargoDialogue(npc)
            current == STAGE_CARGO_RUN -> {
                startDialogue(npc) {
                    if (!inv.contains(CARGO_CRATE)) {
                        if (inv.isFull()) {
                            chatNpc(neutral, "Clear an inventory space and I'll hand you another cargo crate for Port Sarim.")
                            return@startDialogue
                        }
                        invAdd(inv, CARGO_CRATE, 1)
                        chatNpc(neutral, "Here's a fresh cargo crate. Board your raft at the gangplank and sail it north to Port Sarim!")
                    } else {
                        chatNpc(neutral, "Board your raft at the gangplank here on The Pandemonium and deliver that cargo crate to Port Sarim.")
                    }
                }
            }
            current == STAGE_DELIVERED -> finishQuestDialogue(npc)
            else -> {
                startDialogue(npc) {
                    chatNpc(happy, "Good to see you again, captain! Fair winds and following seas.")
                }
            }
        }
    }

    private suspend fun ProtectedAccess.acquireRaftDialogue(npc: Npc) {
        startDialogue(npc) {
            chatNpc(shocked, "Blimey, you look half-drowned! Will and Anne tossed you overboard, didn't they?")
            chatPlayer(angry, "They took the medallion we salvaged and threw me in the sea! All they left me was this old cup.")
            chatNpc(happy, "Well, you're in luck — I collect old pirate cups, and I happen to have a spare raft moored right at the dock.")
            chatNpc(quiz, "Trade me that cup and the raft is yours!")
            val trade = choice2("Deal! Give me the raft.", true, "Let me think about it.", false)
            if (!trade) {
                chatPlayer(neutral, "Let me think about it.")
                return@startDialogue
            }
            if (inv.contains(OLD_CUP)) {
                invDel(inv, OLD_CUP, 1)
            }
            val pandemonium = SailingPorts.byPortId(PANDEMONIUM_PORT_ID)
            if (pandemonium != null && PlayerBoats.all(player).isEmpty()) {
                val slot = PlayerBoats.freeSlot(player) ?: 1
                PlayerBoats.add(player, slot, BoatType.Raft, pandemonium)
            }
            quest.setQuestStage(access, STAGE_HAS_RAFT)
            chatNpc(happy, "She's all yours! Talk to me again when you're ready for your maiden cargo run back to Port Sarim.")
        }
    }

    private suspend fun ProtectedAccess.giveCargoDialogue(npc: Npc) {
        startDialogue(npc) {
            chatNpc(happy, "Ready to take your new raft out for its maiden voyage?")
            if (inv.isFull()) {
                chatNpc(neutral, "You'll need at least one free inventory space to carry the cargo crate.")
                return@startDialogue
            }
            invAdd(inv, CARGO_CRATE, 1)
            quest.setQuestStage(access, STAGE_CARGO_RUN)
            chatNpc(
                neutral,
                "Take this cargo crate, board your raft at the Pandemonium gangplank, and sail north to Port Sarim. " +
                    "Hand it over at the Port Sarim docks, then come back to me to wrap things up!",
            )
        }
    }

    private suspend fun ProtectedAccess.deliverCargoDialogue(npc: Npc) {
        startDialogue(npc) {
            if (!inv.contains(CARGO_CRATE)) {
                chatNpc(quiz, "Did you drop the cargo crate from The Pandemonium? Go grab another from Ribs.")
                return@startDialogue
            }
            invDel(inv, CARGO_CRATE, 1)
            statAdvance(SAILING, CARGO_DELIVERY_XP)
            quest.setQuestStage(access, STAGE_DELIVERED)
            chatNpc(shocked, "Well I'll be — you actually made it back from The Pandemonium with your own raft and a cargo delivery!")
            chatNpc(neutral, "Fair play to you. Head back to Ribs on The Pandemonium to claim your full sailing papers.")
        }
    }

    private suspend fun ProtectedAccess.finishQuestDialogue(npc: Npc) {
        startDialogue(npc) {
            chatNpc(happy, "Word travels fast — you made your first cargo delivery to Port Sarim without sinking!")
            chatNpc(happy, "You're officially a captain now. Take these supplies, your Captain's log, and enjoy the open seas!")
        }
        quest.setQuestStage(this, quest.maxSteps)
    }

    override fun subTitle(): String =
        "speaking to <col=800000>Will</col> or <col=800000>Anne</col> on the <col=800000>Port Sarim docks</col>."

    override fun questLog(player: ProtectedAccess): String =
        questJournal(player) {
            val current = quest.getQuestStage(access.player)
            if (current >= STAGE_ACCEPTED) {
                strike("I agreed to help Will and Anne with a salvaging job south of Port Sarim.")
            }
            when {
                current == STAGE_ACCEPTED ->
                    line("I should speak to <red>Will</red> or <red>Anne</red> on the Port Sarim docks when I am ready to set sail.")
                current == STAGE_WASHED_UP -> {
                    strike("Will and Anne betrayed me after we salvaged a medallion and shoved me overboard.")
                    line("I washed up on <red>The Pandemonium</red>. I should speak to <red>Ribs</red> on the island to find a way off.")
                }
                current == STAGE_HAS_RAFT -> {
                    strike("I traded my old cup to Ribs for my very own raft.")
                    line("I should speak to <red>Ribs</red> on The Pandemonium to pick up cargo for my maiden voyage back to Port Sarim.")
                }
                current == STAGE_CARGO_RUN -> {
                    strike("I traded my old cup to Ribs for my very own raft and picked up a cargo crate.")
                    line("I need to board my raft at <red>The Pandemonium</red> and deliver the cargo crate to <red>Will</red> or <red>Anne</red> at the Port Sarim docks.")
                }
                current == STAGE_DELIVERED -> {
                    strike("I sailed my raft to Port Sarim and delivered the cargo crate.")
                    line("I should return to <red>Ribs</red> on <red>The Pandemonium</red> to complete the quest and unlock Sailing.")
                }
            }
        }

    override fun completedLog(player: ProtectedAccess): String =
        completionJournal(player) {
            strike("I helped Will and Anne on a salvaging voyage, survived their betrayal, and earned my own raft on The Pandemonium.")
            strike("I completed my maiden cargo run back to Port Sarim and became a certified captain.")
        }

    public companion object {
        public const val QUEST_KEY: String = "quest_pandemonium"
        public const val VARBIT_PANDEMONIUM: String = "varbit.sailing_intro"

        public const val STAGE_NOT_STARTED: Int = 0
        public const val STAGE_ACCEPTED: Int = 10
        public const val STAGE_WASHED_UP: Int = 20
        public const val STAGE_HAS_RAFT: Int = 30
        public const val STAGE_CARGO_RUN: Int = 40
        public const val STAGE_DELIVERED: Int = 50

        private const val SAILING = "stat.sailing"
        private const val COMPLETION_XP = 300.0
        private const val CARGO_DELIVERY_XP = 100.0
        private const val PANDEMONIUM_PORT_ID = 1

        private const val WILL_SARIM = "npc.sailing_intro_will_sarim"
        private const val ANNE_SARIM = "npc.sailing_intro_anne_sarim"
        private const val RIBS_PANDEMONIUM = "npc.sailing_intro_ribs_vis"

        private const val OLD_CUP = "obj.sailing_intro_cup"
        private const val CARGO_CRATE = "obj.sailing_intro_cargo_crate"
        private const val REPAIR_KIT = "obj.boat_repair_kit"
        private const val CAPTAINS_LOG = "obj.sailing_log_initial"
        private const val SAWMILL_COUPON = "obj.sawmill_coupon_oak"

        private const val OVERBOARD_SEQ = "seq.sailing_intro_human_overboard"
        private val PANDEMONIUM_SHORE = CoordGrid(3068, 2987, 0)
        private val RIBS_TILE = CoordGrid(3056, 2974, 0)

        /** True once the player has their raft during Pandemonium or has completed the quest. */
        public fun mayBoardBoat(player: Player): Boolean =
            player.vars[VARBIT_PANDEMONIUM] >= STAGE_HAS_RAFT
    }
}
