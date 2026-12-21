package org.rsmod.content.skills.sailing.scripts

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.game.process.GameLifecycle
import org.rsmod.api.player.output.MiscOutput
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.script.onEvent
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpNpc1
import org.rsmod.api.script.onPlayerLogout
import org.rsmod.content.quest.manager.ItemRewardDisplay
import org.rsmod.content.quest.manager.QuestScript
import org.rsmod.content.quest.manager.rewards
import org.rsmod.content.skills.sailing.Boat
import org.rsmod.content.skills.sailing.BoatBoarded
import org.rsmod.content.skills.sailing.BoatDeck
import org.rsmod.content.skills.sailing.BoatLeft
import org.rsmod.content.skills.sailing.BoatLocSpec
import org.rsmod.content.skills.sailing.BoatSidepanel
import org.rsmod.content.skills.sailing.BoatType
import org.rsmod.content.skills.sailing.DeckTile
import org.rsmod.content.skills.sailing.PlayerBoats
import org.rsmod.content.skills.sailing.SailingBoats
import org.rsmod.content.skills.sailing.SailingPorts
import org.rsmod.content.skills.sailing.WindCatcher
import org.rsmod.content.skills.sailing.setVarbit
import org.rsmod.events.EventBus
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.map.zone.ZoneKey
import org.rsmod.plugin.scripts.ScriptContext

public class PandemoniumQuest
@Inject
constructor(
    private val boats: SailingBoats,
    private val eventBus: EventBus,
    private val npcRepo: NpcRepository,
) :
    QuestScript(
        questKey = QUEST_KEY,
        questVarp = "varp.sailing_intro",
        rewards =
            rewards {
                xp(SAILING, COMPLETION_XP)
                item(SAWMILL_COUPON, 25, label = "25 Sawmill coupons")
                item(REPAIR_KIT, 2, label = "2 Boat repair kits")
                item(SPYGLASS, 1, label = "A spyglass")
                extra("Access to the Sailing skill")
                extra("Access to the Pandemonium")
                extra("A raft")
            },
        completedQuestItemDisplay = ItemRewardDisplay(MEDALLION, zoom = 260),
        questVarbit = "varbit.sailing_intro",
        completeJingle = "jingle.quest_complete_1",
    ) {
    private val voyageBoats = HashMap<Player, Boat>()
    private val voyageNpcs = HashMap<Player, List<Npc>>()
    private val reachedWreckNotified = HashSet<Player>()
    private var islandNpcsSpawned = false

    override fun ScriptContext.init() {
        onOpNpc1(WILL_SARIM) { talkToWillOrAnne(it.npc, isWill = true) }
        onOpNpc1(ANNE_SARIM) { talkToWillOrAnne(it.npc, isWill = false) }
        onOpNpc1(WILL_BOAT) { talkToWillOrAnneOnBoat(it.npc, isWill = true) }
        onOpNpc1(ANNE_BOAT) { talkToWillOrAnneOnBoat(it.npc, isWill = false) }
        onOpNpc1(STEVE_BEANIE) { talkToSteve(it.npc) }
        onOpNpc1(RIBS_PANDEMONIUM) { talkToRibs(it.npc) }
        onOpNpc1(JUNIOR_JIM) { talkToJuniorJim(it.npc) }
        onOpNpc1(OLD_GROG) { talkToOldGrog(it.npc) }
        onOpNpc1(OLD_GROG_VIS) { talkToOldGrog(it.npc) }
        onOpLoc1(INTRO_SALVAGING_HOOK) { salvageIntroWreck() }
        onOpLoc1(PORT_SARIM_LEDGER_TABLE) { usePortSarimLedger() }
        onOpLoc1(PANDEMONIUM_LEDGER_TABLE) { usePandemoniumLedger() }
        onEvent<GameLifecycle.StartCycle> {
            if (!islandNpcsSpawned) {
                islandNpcsSpawned = true
                spawnPandemoniumQuestNpcs()
            }
            tickVoyages()
        }
        onPlayerLogout {
            voyageBoats.remove(player)
            despawnVoyageNpcs(player)
            reachedWreckNotified.remove(player)
        }
    }

    private fun spawnPandemoniumQuestNpcs() {
        spawnIfMissing(JUNIOR_JIM, JIM_TILE)
        spawnIfMissing(OLD_GROG_VIS, GROG_TILE)
    }

    private fun spawnIfMissing(gameval: String, coords: CoordGrid) {
        val id = gameval.asRSCM(RSCMType.NPC)
        val existing = npcRepo.findAll(ZoneKey.from(coords)).any { it.id == id }
        if (!existing) {
            npcRepo.add(Npc(gameval, coords), Int.MAX_VALUE)
        }
    }

    private fun despawnVoyageNpcs(player: Player) {
        val npcs = voyageNpcs.remove(player) ?: return
        for (npc in npcs) {
            npcRepo.del(npc, 0)
        }
    }

    private suspend fun ProtectedAccess.talkToWillOrAnneOnBoat(npc: Npc, isWill: Boolean) {
        val atWreck = player.vars[VARBIT_REACHED_WRECK] > 0
        startDialogue(npc) {
            if (!atWreck) {
                if (isWill) {
                    chatNpc(happy, "Take the helm and steer us south to the shipwreck in the Bay of Sarim!")
                    chatNpc(neutral, "Don't forget to raise the sails once you're at the wheel.")
                } else {
                    chatNpc(happy, "You're on helm duty! Head south to the wreck just north of The Pandemonium.")
                }
            } else {
                chatNpc(happy, "We're right over the shipwreck! Lower the salvaging hook on deck to pull up what's down there.")
            }
        }
    }

    private fun tickVoyages() {
        if (voyageBoats.isEmpty()) return
        val iter = voyageBoats.entries.iterator()
        while (iter.hasNext()) {
            val (player, boat) = iter.next()
            if (!player.isSlotAssigned || boats.boatOf(player) !== boat) {
                iter.remove()
                despawnVoyageNpcs(player)
                reachedWreckNotified.remove(player)
                continue
            }
            val pos = CoordGrid(boat.motion.tileX, boat.motion.tileZ, 0)
            if (pos.x in WRECK_MIN_X..WRECK_MAX_X && pos.z in WRECK_MIN_Z..WRECK_MAX_Z && reachedWreckNotified.add(player)) {
                player.setVarbit(VARBIT_REACHED_WRECK, 1)
                if (quest.getQuestStage(player) < STAGE_AT_WRECK) {
                    player.setVarbit(VARBIT_PANDEMONIUM, STAGE_AT_WRECK)
                }
                player.mes("Anne: Stop here! Lower the salvaging hook on deck!")
            }
        }
    }

    private fun ProtectedAccess.takeShipyardTool(obj: String, label: String) {
        if (inv.contains(obj)) {
            mes("You already have $label.")
            return
        }
        if (inv.freeSpace() == 0) {
            mes("You don't have enough inventory space.")
            return
        }
        invAdd(inv, obj, 1)
        mes("You take $label from the crate.")
    }

    /* Port Sarim: Will & Anne */

    private suspend fun ProtectedAccess.talkToWillOrAnne(npc: Npc, isWill: Boolean) {
        val current = quest.getQuestStage(player)
        when {
            current < STAGE_STARTED -> startQuestDialogue(npc, isWill)
            current < STAGE_WASHED_UP -> boardIntroVoyageDialogue(npc)
            current >= quest.maxSteps -> {
                startDialogue(npc) {
                    chatNpc(neutral, "Still sailing the seas, eh? Don't take it personally — business is business.")
                }
            }
            else -> {
                startDialogue(npc) {
                    chatNpc(neutral, "You've got your own boat to worry about now. Check in on The Pandemonium.")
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
            chatNpc(quiz, "What do you say? Fancy an interview out on the water?")
            val accepted = choice2("Sure, I'll help you out.", true, "Not right now.", false)
            if (!accepted) {
                chatPlayer(neutral, "Not right now, maybe later.")
                return@startDialogue
            }
            chatPlayer(happy, "Sure, I'll help you out!")
            quest.setQuestStage(access, STAGE_READY_TO_BOARD)
            chatNpc(happy, "Brilliant! Let us know when you're ready, and we'll hop aboard!")
        }
    }

    private suspend fun ProtectedAccess.boardIntroVoyageDialogue(npc: Npc) {
        startDialogue(npc) {
            chatNpc(quiz, "Ready to hop aboard our ship and sail south to the shipwreck in the Bay of Sarim?")
            val ready = choice2("Let's set sail!", true, "Give me a moment.", false)
            if (!ready) {
                chatPlayer(neutral, "Give me a moment.")
                return@startDialogue
            }
            chatPlayer(happy, "Let's set sail!")
        }
        launchIntroBoat()
    }

    private fun ProtectedAccess.launchIntroBoat() {
        if (player.worldEntity != null) {
            mes("You're already on a boat.")
            return
        }
        val portSarim = SailingPorts.byPortId(PORT_SARIM_ID) ?: return
        val hookSpec = listOf(BoatLocSpec(INTRO_SALVAGING_HOOK, 3, 4, 1, 10, interactive = true))
        val boat =
            boats.spawn(
                owner = player,
                slot = 1,
                type = BoatType.Skiff,
                placement = portSarim.mooring(BoatType.Skiff),
                facilityLocs = hookSpec,
                ownerOnly = true,
            )
        if (boat == null) {
            mes("Will and Anne's ship can't be launched right now. Please try again shortly.")
            return
        }
        boat.dockedAt = portSarim
        BoatDeck.setClothOps(boat, set = false)
        player.worldEntity = boat.entity
        telejump(boat.deck(BoatType.Skiff.boardingTile))
        BoatSidepanel.sendBoarded(this, boat, eventBus)
        eventBus.publish(BoatBoarded(player, boat))
        voyageBoats[player] = boat
        val willNpc = Npc(WILL_BOAT, boat.deck(DeckTile(2, 3)))
        val anneNpc = Npc(ANNE_BOAT, boat.deck(DeckTile(4, 3)))
        npcRepo.add(willNpc, Int.MAX_VALUE)
        npcRepo.add(anneNpc, Int.MAX_VALUE)
        voyageNpcs[player] = listOf(willNpc, anneNpc)
        reachedWreckNotified.remove(player)
        player.setVarbit(VARBIT_REACHED_WRECK, 0)
        quest.setQuestStage(this, STAGE_AT_HELM)
        MiscOutput.hintArrowTile(player, WRECK_COORDS, 0)
        mes("Anne: Take the helm when ready and sail south to the shipwreck in the Bay of Sarim!")
    }

    private suspend fun ProtectedAccess.salvageIntroWreck() {
        val boat = voyageBoats[player]
        if (boat == null || boats.boatAboard(player) !== boat) {
            return
        }
        val pos = CoordGrid(boat.motion.tileX, boat.motion.tileZ, 0)
        if (pos.chebyshevDistance(WRECK_COORDS) > WRECK_REACH_RADIUS) {
            mes("You need to sail closer to the shipwreck in the Bay of Sarim before lowering the hook.")
            return
        }
        SailingScript.releaseHelm(player, boat, stop = true)
        anim(SALVAGE_DROP_SEQ)
        delay(2)
        if (!inv.contains(OLD_CUP) && inv.freeSpace() > 0) {
            invAdd(inv, OLD_CUP, 1)
        }
        if (!inv.contains(MEDALLION) && inv.freeSpace() > 0) {
            invAdd(inv, MEDALLION, 1)
        }
        startDialogue {
            mesbox("You use the salvaging hook to gather an old cup and a mysterious medallion.")
            invDel(inv, MEDALLION, 1)
            mesbox("Will snatches the medallion while Anne laughs: 'You can keep the old cup — we don't need extra weight on board!'")
            anim(OVERBOARD_SEQ)
            mesbox("Anne shoves you overboard! You splash into the cold sea and wash up on the beach of The Pandemonium...")
        }
        voyageBoats.remove(player)
        despawnVoyageNpcs(player)
        reachedWreckNotified.remove(player)
        boats.despawn(boat)
        player.worldEntity = null
        BoatSidepanel.sendLeft(player, eventBus)
        WindCatcher.left(player)
        eventBus.publish(BoatLeft(player, boat, disembarked = false))
        telejump(PANDEMONIUM_BEACH)
        quest.setQuestStage(this, STAGE_WASHED_UP)
        MiscOutput.hintArrowTile(player, STEVE_TILE, 0)
        mes("You wash up on the beach of The Pandemonium. Head south to speak with 'Squawking' Steve Beanie.")
    }

    /* The Pandemonium: Steve Beanie, Ribs, Junior Jim, Old Grog */

    private suspend fun ProtectedAccess.talkToSteve(npc: Npc) {
        MiscOutput.hintArrowReset(player)
        val current = quest.getQuestStage(player)
        when {
            current < STAGE_WASHED_UP -> {
                startDialogue(npc) {
                    chatNpc(neutral, "Welcome to The Pandemonium! If you're looking to get into sailing, talk to Will and Anne at the Port Sarim docks.")
                }
            }
            current == STAGE_WASHED_UP -> {
                startDialogue(npc) {
                    chatNpc(shocked, "Blimey, you look half-drowned! Welcome to The Pandemonium — the finest pirate hub on the sea.")
                    chatPlayer(angry, "Will and Anne took the medallion we salvaged and tossed me overboard!")
                    chatNpc(neutral, "Classic Will and Anne. Before you worry about getting off the island, go have a word with Ribs over there — he knows all about the local legends.")
                    quest.setQuestStage(access, STAGE_TALK_TO_RIBS)
                    MiscOutput.hintArrowTile(player, RIBS_TILE, 0)
                }
            }
            current == STAGE_TALK_TO_RIBS -> {
                startDialogue(npc) {
                    chatNpc(neutral, "Go have a chat with Ribs over there, then come back to me.")
                }
            }
            current == STAGE_RETURN_TO_STEVE -> {
                startDialogue(npc) {
                    chatNpc(happy, "Heard Ribs' tale of Barnacle Barnaby, eh? Now if you want your own vessel to get back out on the water, go see Junior Jim down by the docks.")
                    quest.setQuestStage(access, STAGE_TALK_TO_JIM)
                    MiscOutput.hintArrowTile(player, JIM_TILE, 0)
                }
            }
            current in STAGE_TALK_TO_JIM until STAGE_FINISH_AT_STEVE -> {
                startDialogue(npc) {
                    chatNpc(neutral, "Speak with Junior Jim down at the docks about getting your raft sorted and running cargo.")
                }
            }
            current == STAGE_FINISH_AT_STEVE -> {
                startDialogue(npc) {
                    chatNpc(happy, "Word travels fast — Junior Jim says you pulled off your first Port Sarim cargo run without a scratch!")
                    mesbox("Old Grog grumbles that you'd better upgrade from that rickety raft if you plan to survive the deeper seas, then departs.")
                    quest.setQuestStage(access, STAGE_GROG_DEPARTED)
                    chatNpc(happy, "Pay Old Grog no mind! You're officially a captain now. Take these sawmill coupons and enjoy the open seas!")
                }
                quest.setQuestStage(this, quest.maxSteps)
            }
            else -> {
                startDialogue(npc) {
                    chatNpc(happy, "Good to see you again, captain! Fair winds and following seas.")
                }
            }
        }
    }

    private suspend fun ProtectedAccess.talkToRibs(npc: Npc) {
        MiscOutput.hintArrowReset(player)
        val current = quest.getQuestStage(player)
        when {
            current == STAGE_TALK_TO_RIBS -> {
                startDialogue(npc) {
                    chatNpc(neutral, "Ah, a fresh face! Steve sent you over, did he?")
                    chatNpc(neutral, "Let me tell you the tale of Barnacle Barnaby and the Crimson Kraken — out beyond the Bay of Sarim lie waters that'll test any captain's mettle.")
                    chatNpc(happy, "Head back to Steve Beanie now — he'll point you toward getting your own boat.")
                    quest.setQuestStage(access, STAGE_RETURN_TO_STEVE)
                    MiscOutput.hintArrowTile(player, STEVE_TILE, 0)
                }
            }
            else -> {
                startDialogue(npc) {
                    chatNpc(neutral, "Keep an eye out for the Crimson Kraken out there, sailor.")
                }
            }
        }
    }

    private suspend fun ProtectedAccess.talkToJuniorJim(npc: Npc) {
        MiscOutput.hintArrowReset(player)
        val current = quest.getQuestStage(player)
        when {
            current < STAGE_TALK_TO_JIM -> {
                startDialogue(npc) {
                    chatNpc(neutral, "I'm Junior Jim — I look after the rafts and cargo here on The Pandemonium. Have a word with Steve Beanie first.")
                }
            }
            current == STAGE_TALK_TO_JIM -> {
                startDialogue(npc) {
                    chatNpc(happy, "Steve sent you down for a boat? I've got a spare 1x3 raft moored at the gangplank, if you've got something to trade.")
                    mesbox("You show the cup to Junior Jim.")
                    chatNpc(shocked, "Hold on — is that an old pirate cup? I'll gladly trade my raft for that!")
                    val deal = choice2("Give the cup to Junior Jim.", true, "Not right now.", false)
                    if (!deal) {
                        chatPlayer(neutral, "Not right now.")
                        return@startDialogue
                    }
                    if (inv.contains(OLD_CUP)) {
                        invDel(inv, OLD_CUP, 1)
                    }
                    mesbox("You give the cup to Junior Jim.")
                    val pandemonium = SailingPorts.byPortId(PANDEMONIUM_PORT_ID)
                    if (pandemonium != null && PlayerBoats.all(player).isEmpty()) {
                        val slot = PlayerBoats.freeSlot(player) ?: 1
                        PlayerBoats.add(player, slot, BoatType.Raft, pandemonium)
                    }
                    if (!inv.contains(CAPTAINS_LOG_INITIAL) && !inv.isFull()) {
                        invAdd(inv, CAPTAINS_LOG_INITIAL, 1)
                    }
                    quest.setQuestStage(access, STAGE_CARGO_TASK)
                    chatNpc(
                        happy,
                        "The raft is yours, and I've fitted her with a cargo hold! Take this captain's log too — " +
                            "I've logged a favour for you: sail north to Port Sarim, pick up a cargo crate from the Port Sarim ledger table, " +
                            "and bring it back to the Pandemonium ledger table!",
                    )
                    MiscOutput.hintArrowTile(player, PANDEMONIUM_GANGPLANK_TILE, 0)
                }
            }
            current in STAGE_CARGO_TASK until STAGE_DELIVERED_CARGO -> {
                startDialogue(npc) {
                    chatNpc(
                        neutral,
                        "Board your raft at the Pandemonium gangplank, sail north to Port Sarim to grab the cargo crate from the ledger table, " +
                            "then sail it back and deliver it at the Pandemonium ledger table!",
                    )
                }
            }
            current == STAGE_DELIVERED_CARGO -> {
                startDialogue(npc) {
                    chatNpc(happy, "Nice work delivering that cargo crate! I've stashed a couple of boat repair kits for you and updated your captain's log.")
                    if (inv.contains(CAPTAINS_LOG_INITIAL)) {
                        invDel(inv, CAPTAINS_LOG_INITIAL, 1)
                    }
                    if (!inv.contains(CAPTAINS_LOG_FULL) && !inv.isFull()) {
                        invAdd(inv, CAPTAINS_LOG_FULL, 1)
                    }
                    if (!inv.isFull()) {
                        invAdd(inv, REPAIR_KIT, 2)
                    }
                    player.setVarbit(VARBIT_RECEIVED_REPAIR_KITS, 1)
                    quest.setQuestStage(access, STAGE_FINISH_AT_STEVE)
                    MiscOutput.hintArrowTile(player, STEVE_TILE, 0)
                    chatNpc(happy, "Go check back in with Steve Beanie — he'll wrap everything up for you!")
                }
            }
            else -> {
                startDialogue(npc) {
                    chatNpc(happy, "Treat that raft well, captain!")
                }
            }
        }
    }

    private suspend fun ProtectedAccess.talkToOldGrog(npc: Npc) {
        startDialogue(npc) {
            chatNpc(neutral, "Hmph. A raft's fine for the Bay of Sarim, but you'll need a proper skiff or sloop for the deep seas.")
        }
    }

    /* Port Sarim & Pandemonium Ledger Tables */

    private suspend fun ProtectedAccess.usePortSarimLedger() {
        val current = quest.getQuestStage(player)
        if (current < STAGE_CARGO_TASK || current >= STAGE_DELIVERED_CARGO) {
            mes("You check the Port Sarim loading bay ledger table.")
            return
        }
        if (inv.contains(CARGO_CRATE)) {
            mes("You already have the cargo crate for The Pandemonium.")
            return
        }
        if (inv.isFull()) {
            mes("You need at least one free inventory space to pick up the cargo crate.")
            return
        }
        invAdd(inv, CARGO_CRATE, 1)
        quest.setQuestStage(this, STAGE_RETURNING_CARGO)
        mes("You pick up the cargo crate from the Port Sarim ledger table. Sail it back to the Pandemonium ledger table!")
    }

    private suspend fun ProtectedAccess.usePandemoniumLedger() {
        val current = quest.getQuestStage(player)
        if (current < STAGE_CARGO_TASK || current >= STAGE_DELIVERED_CARGO) {
            mes("You check the Pandemonium loading bay ledger table.")
            return
        }
        if (!inv.contains(CARGO_CRATE)) {
            mes("You need to sail to Port Sarim and pick up the cargo crate from the Port Sarim ledger table first.")
            return
        }
        invDel(inv, CARGO_CRATE, 1)
        statAdvance(SAILING, CARGO_DELIVERY_XP)
        quest.setQuestStage(this, STAGE_DELIVERED_CARGO)
        MiscOutput.hintArrowTile(player, JIM_TILE, 0)
        mes("You deliver the cargo crate to the Pandemonium ledger table! Speak to Junior Jim.")
    }

    override fun subTitle(): String =
        "speaking to <col=800000>Will</col> or <col=800000>Anne</col> on the <col=800000>Port Sarim docks</col>."

    override fun questLog(player: ProtectedAccess): String =
        questJournal(player) {
            val current = quest.getQuestStage(access.player)
            if (current >= STAGE_READY_TO_BOARD) {
                strike("I agreed to help Will and Anne with a salvaging job south of Port Sarim.")
            }
            when {
                current < STAGE_WASHED_UP ->
                    line("I should speak to <red>Will</red> or <red>Anne</red> on the Port Sarim docks to board their skiff, sail south to the Bay of Sarim shipwreck, and deploy the salvaging hook.")
                current == STAGE_WASHED_UP -> {
                    strike("Will and Anne betrayed me after we salvaged a medallion and shoved me overboard.")
                    line("I washed up on <red>The Pandemonium</red>. I should speak to <red>'Squawking' Steve Beanie</red>.")
                }
                current == STAGE_TALK_TO_RIBS -> {
                    strike("I spoke with Steve Beanie on The Pandemonium.")
                    line("Steve told me to speak with <red>Ribs</red>.")
                }
                current == STAGE_RETURN_TO_STEVE -> {
                    strike("I listened to Ribs' tale of Barnacle Barnaby.")
                    line("I should return to <red>Steve Beanie</red>.")
                }
                current == STAGE_TALK_TO_JIM -> {
                    strike("Steve Beanie told me to visit the docks for a boat.")
                    line("I should speak to <red>Junior Jim</red> at the Pandemonium docks.")
                }
                current in STAGE_CARGO_TASK until STAGE_DELIVERED_CARGO -> {
                    strike("I traded my old cup to Junior Jim for a raft and a captain's log.")
                    line("I need to sail my raft north to <red>Port Sarim</red>, pick up a cargo crate from the <red>Port Sarim ledger table</red>, and deliver it to the <red>Pandemonium ledger table</red>.")
                }
                current == STAGE_DELIVERED_CARGO -> {
                    strike("I delivered the cargo crate to the Pandemonium ledger table.")
                    line("I should speak to <red>Junior Jim</red> at the Pandemonium docks.")
                }
                current >= STAGE_FINISH_AT_STEVE -> {
                    strike("Junior Jim upgraded my captain's log and gave me boat repair kits.")
                    line("I should return to <red>Steve Beanie</red> on <red>The Pandemonium</red> to complete the quest.")
                }
            }
        }

    override fun completedLog(player: ProtectedAccess): String =
        completionJournal(player) {
            strike("I sailed with Will and Anne to the Bay of Sarim shipwreck, survived their betrayal, and washed up on The Pandemonium.")
            strike("I met Steve Beanie, Ribs, and Junior Jim, traded my cup for a raft, and completed my maiden cargo run from Port Sarim.")
        }

    public companion object {
        public const val QUEST_KEY: String = "quest_pandemonium"
        public const val VARBIT_PANDEMONIUM: String = "varbit.sailing_intro"
        private const val VARBIT_REACHED_WRECK: String = "varbit.sailing_intro_reached_wreck"
        private const val VARBIT_RECEIVED_REPAIR_KITS: String = "varbit.sailing_intro_received_repairkits"

        public const val STAGE_NOT_STARTED: Int = 0
        public const val STAGE_STARTED: Int = 2
        public const val STAGE_READY_TO_BOARD: Int = 4
        public const val STAGE_AT_HELM: Int = 10
        public const val STAGE_AT_WRECK: Int = 14
        public const val STAGE_WASHED_UP: Int = 16
        public const val STAGE_TALK_TO_RIBS: Int = 20
        public const val STAGE_RETURN_TO_STEVE: Int = 22
        public const val STAGE_TALK_TO_JIM: Int = 24
        public const val STAGE_CARGO_TASK: Int = 34
        public const val STAGE_RETURNING_CARGO: Int = 40
        public const val STAGE_DELIVERED_CARGO: Int = 44
        public const val STAGE_FINISH_AT_STEVE: Int = 46
        public const val STAGE_GROG_DEPARTED: Int = 48

        private const val SAILING = "stat.sailing"
        private const val COMPLETION_XP = 300.0
        private const val CARGO_DELIVERY_XP = 100.0
        private const val PORT_SARIM_ID = 0
        private const val PANDEMONIUM_PORT_ID = 1

        private const val WILL_SARIM = "npc.sailing_intro_will_sarim"
        private const val ANNE_SARIM = "npc.sailing_intro_anne_sarim"
        private const val WILL_BOAT = "npc.sailing_intro_will_boat"
        private const val ANNE_BOAT = "npc.sailing_intro_anne_boat"
        private const val STEVE_BEANIE = "npc.steve_beanie"
        private const val RIBS_PANDEMONIUM = "npc.sailing_intro_ribs_vis"
        private const val JUNIOR_JIM = "npc.junior_jim"
        private const val OLD_GROG = "npc.sailing_intro_grog"
        private const val OLD_GROG_VIS = "npc.sailing_intro_grog_vis"

        private const val INTRO_SALVAGING_HOOK = "loc.sailing_intro_salvaging_hook_ops"
        private const val PORT_SARIM_LEDGER_TABLE = "loc.dock_loading_bay_ledger_table_port_sarim"
        private const val PANDEMONIUM_LEDGER_TABLE = "loc.dock_loading_bay_ledger_table_pandemonium"

        private const val OLD_CUP = "obj.sailing_intro_cup"
        private const val MEDALLION = "obj.sailing_intro_medallion"
        private const val CARGO_CRATE = "obj.sailing_intro_cargo_crate"
        private const val REPAIR_KIT = "obj.boat_repair_kit"
        private const val SPYGLASS = "obj.sailing_charting_spyglass"
        private const val HAMMER = "obj.hammer"
        private const val SAW = "obj.poh_saw"
        private const val CAPTAINS_LOG_INITIAL = "obj.sailing_log_initial"
        private const val CAPTAINS_LOG_FULL = "obj.sailing_log"
        private const val SAWMILL_COUPON = "obj.sawmill_coupon"

        private const val SALVAGE_DROP_SEQ = "seq.sailing_human_salvage_hook_kandarin_2x5_drop01"
        private const val OVERBOARD_SEQ = "seq.sailing_intro_human_overboard"

        private const val WRECK_MIN_X = 3018
        private const val WRECK_MAX_X = 3040
        private const val WRECK_MIN_Z = 3030
        private const val WRECK_MAX_Z = 3050
        private val WRECK_COORDS = CoordGrid(3031, 3039, 0)
        private const val WRECK_REACH_RADIUS = 12
        private val PANDEMONIUM_BEACH = CoordGrid(3034, 2995, 0)
        private val STEVE_TILE = CoordGrid(3050, 2966, 0)
        private val RIBS_TILE = CoordGrid(3051, 2974, 0)
        private val JIM_TILE = CoordGrid(3058, 2980, 0)
        private val GROG_TILE = CoordGrid(3049, 2968, 0)
        private val PANDEMONIUM_GANGPLANK_TILE = CoordGrid(3070, 2987, 0)

        /** True once the player has their raft during Pandemonium or has completed the quest. */
        public fun mayBoardBoat(player: Player): Boolean =
            player.vars[VARBIT_PANDEMONIUM] >= STAGE_CARGO_TASK
    }
}
