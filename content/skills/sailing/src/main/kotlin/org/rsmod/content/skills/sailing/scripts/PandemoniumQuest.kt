package org.rsmod.content.skills.sailing.scripts

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.NpcMode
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
import org.rsmod.content.skills.sailing.CargoHold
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
        onOpNpc1(WILL_SARIM) { talkToWillOrAnne(it.npc) }
        onOpNpc1(ANNE_SARIM) { talkToWillOrAnne(it.npc) }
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
                voyageNpcs[player]?.firstOrNull()?.say("I think this is it! Let's stop here!")
                player.mes("Will: I think this is it! Let's stop here! Lower the salvaging hook on deck!")
            }
        }
    }

    /* Port Sarim: Will & Anne */

    private suspend fun ProtectedAccess.talkToWillOrAnne(npc: Npc) {
        val current = quest.getQuestStage(player)
        when {
            current < STAGE_READY_TO_BOARD -> startQuestDialogue(npc)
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

    private suspend fun ProtectedAccess.startQuestDialogue(npc: Npc) {
        val name = player.displayName
        var launch = false
        startDialogue(npc) {
            chatNpcSpecific(
                "Anne",
                ANNE_SARIM,
                happy,
                "Ah, look what we have here, Will! This looks like someone who needs a good job!",
            )
            chatPlayer(quiz, "What?")
            chatNpcSpecific(
                "Will",
                WILL_SARIM,
                happy,
                "Goodness, Anne, I think you're right! This one's clearly never worked an honest day in their life, and it's about time someone changed that!",
            )
            chatPlayer(quiz, "But I don't need a...")
            chatNpcSpecific(
                "Anne",
                ANNE_SARIM,
                happy,
                "Well, let's not waste any more time! Stranger, are you ready for your interview?",
            )
            val start = choice2("Yes.", true, "No.", false, title = "Start the Pandemonium quest?")
            if (!start) {
                chatPlayer(neutral, "No thanks.")
                return@startDialogue
            }
            quest.setQuestStage(this@startQuestDialogue, STAGE_STARTED)
            chatPlayer(quiz, "I guess so...?")
            chatNpcSpecific("Anne", ANNE_SARIM, happy, "Let's get you started with a nice easy question: What is your name?")
            chatPlayer(neutral, "$name.")
            chatNpcSpecific("Anne", ANNE_SARIM, happy, "Pleased to meet you, $name. I'm Anne, and this is Will.")
            chatNpcSpecific("Will", WILL_SARIM, happy, "Next question: Do you have any experience captaining a ship?")
            chatPlayer(neutral, "Not really...")
            chatNpcSpecific("Will", WILL_SARIM, sad, "Oh...")
            chatNpcSpecific("Anne", ANNE_SARIM, happy, "Will, it's important we not be too picky! It's a competitive market, after all.")
            chatNpcSpecific(
                "Anne",
                ANNE_SARIM,
                happy,
                "Okay, final question: Do you agree to waive all rights to pursue legal action against your new employer in the event of injury or horrific death?",
            )
            chatPlayer(quiz, "Is that likely to happen?")
            chatNpcSpecific("Will", WILL_SARIM, happy, "Not at all!")
            chatPlayer(quiz, "I'm not sure if I...")
            chatNpcSpecific(
                "Anne",
                ANNE_SARIM,
                happy,
                "Excellent! Well then, $name, I'm pleased to say that we have the results of your interview. You bring some impressive stuff to the table. We'd love to offer you the role!",
            )
            chatNpcSpecific("Will", WILL_SARIM, happy, "Congratulations!")
            chatPlayer(quiz, "Thanks... only, you didn't actually mention what the role was...")
            chatNpcSpecific(
                "Anne",
                ANNE_SARIM,
                happy,
                "Ah, how forgetful of us! Given that you've already accepted, how about we discuss the details on our ship.",
            )
            chatPlayer(quiz, "But I didn't accept anything...")
            chatNpcSpecific("Will", WILL_SARIM, happy, "Just let us know when you're ready, and we'll hop aboard!")
            quest.setQuestStage(this@startQuestDialogue, STAGE_READY_TO_BOARD)
            val ready = choice2("I guess I'm ready...", true, "Give me a moment.", false)
            if (!ready) {
                chatPlayer(neutral, "Give me a moment.")
                return@startDialogue
            }
            chatPlayer(quiz, "I guess I'm ready...")
            chatNpcSpecific("Will", WILL_SARIM, happy, "Then let us away!")
            launch = true
        }
        if (launch) {
            launchIntroBoat()
        }
    }

    private suspend fun ProtectedAccess.boardIntroVoyageDialogue(npc: Npc) {
        startDialogue(npc) {
            val ready = choice2("I guess I'm ready...", true, "Give me a moment.", false)
            if (!ready) {
                chatPlayer(neutral, "Give me a moment.")
                return@startDialogue
            }
            chatPlayer(quiz, "I guess I'm ready...")
            chatNpc(happy, "Then let us away!")
        }
        launchIntroBoat()
    }

    private suspend fun ProtectedAccess.launchIntroBoat() {
        if (player.worldEntity != null) {
            mes("You're already on a boat.")
            return
        }
        val portSarim = SailingPorts.byPortId(PORT_SARIM_ID) ?: return
        val hookSpec =
            listOf(
                BoatLocSpec(
                    loc = INTRO_SALVAGING_HOOK,
                    x = 3,
                    z = 3,
                    level = BoatType.Skiff.deckLevel,
                    shape = 10,
                    angle = 1,
                    interactive = true,
                ),
            )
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
        val willNpc = Npc(WILL_BOAT, boat.deck(DeckTile(4, 3)))
        val anneNpc = Npc(ANNE_BOAT, boat.deck(DeckTile(4, 2)))
        willNpc.mode = NpcMode.None
        anneNpc.mode = NpcMode.None
        npcRepo.add(willNpc, Int.MAX_VALUE)
        npcRepo.add(anneNpc, Int.MAX_VALUE)
        voyageNpcs[player] = listOf(willNpc, anneNpc)
        reachedWreckNotified.remove(player)
        player.setVarbit(VARBIT_REACHED_WRECK, 0)
        quest.setQuestStage(this, STAGE_AT_HELM)
        MiscOutput.hintArrowTile(player, WRECK_COORDS, 0)
        val name = player.displayName
        startDialogue(willNpc) {
            chatNpcSpecific("Will", WILL_BOAT, happy, "Lovely! The open sea!")
            chatPlayer(quiz, "It's not really that open... We haven't even left port yet.")
            chatNpcSpecific("Anne", ANNE_BOAT, happy, "Well, good news, $name, because that's where you come in! You're our new helm!")
            chatPlayer(quiz, "Helm?")
            chatNpcSpecific(
                "Will",
                WILL_BOAT,
                happy,
                "It means you're in charge of the ship's helm! In other words, you're responsible for steering the ship!",
            )
            chatPlayer(quiz, "It's more of a boat really...")
            chatNpcSpecific("Anne", ANNE_BOAT, happy, "Well, we all have to start somewhere!")
            chatPlayer(quiz, "Right... So if I'm manning the helm, what will you two be doing?")
            chatNpcSpecific("Will", WILL_BOAT, happy, "Well, it's simple, isn't it? We're in charge!")
            chatPlayer(quiz, "Have you ever actually done this before?")
            chatNpcSpecific("Anne", ANNE_BOAT, happy, "Many times! Just never on our own ship before! We salvage shipwrecks of course!")
            chatPlayer(neutral, "Of course. Alright then, where is our first wreck?")
            chatNpcSpecific(
                "Will",
                WILL_BOAT,
                happy,
                "We've got a good one to get us started! Last time we were on the Pandemonium, we purchased a map that should lead us to an old pirate wreck.",
            )
            chatNpcSpecific(
                "Anne",
                ANNE_BOAT,
                happy,
                "According to the map, the wreck is just east of the Karamja Shipyard, so south of here. Over to you, $name! Take the helm when ready.",
            )
        }
        anneNpc.say("We need to be going south.")
    }

    private suspend fun ProtectedAccess.talkToWillOrAnneOnBoat(npc: Npc, isWill: Boolean) {
        val atWreck = player.vars[VARBIT_REACHED_WRECK] > 0
        val name = player.displayName
        startDialogue(npc) {
            if (!atWreck) {
                if (isWill) {
                    chatNpc(happy, "According to the map, the wreck is just east of the Karamja Shipyard, so south of here.")
                } else {
                    chatNpc(happy, "Over to you, $name! Take the helm when ready and head south.")
                }
            } else {
                chatNpc(happy, "Right, now that we're here, I think it's time to do some salvaging!")
                chatNpc(happy, "When you're ready, $name, just lower the salvaging hook and let's see what we can find!")
            }
        }
    }

    private suspend fun ProtectedAccess.salvageIntroWreck() {
        val boat = voyageBoats[player]
        if (boat == null || boats.boatAboard(player) !== boat) {
            return
        }
        val pos = CoordGrid(boat.motion.tileX, boat.motion.tileZ, 0)
        if (pos.x !in WRECK_MIN_X..WRECK_MAX_X || pos.z !in WRECK_MIN_Z..WRECK_MAX_Z) {
            if (pos.chebyshevDistance(WRECK_COORDS) > WRECK_REACH_RADIUS) {
                mes("You need to sail closer to the shipwreck in the Bay of Sarim before lowering the hook.")
                return
            }
        }
        SailingScript.releaseHelm(player, boat, stop = true)
        val name = player.displayName
        val willNpc = voyageNpcs[player]?.firstOrNull()
        anim(SALVAGE_DROP_SEQ)
        delay(2)
        if (!inv.contains(OLD_CUP) && inv.freeSpace() > 0) {
            invAdd(inv, OLD_CUP, 1)
        }
        if (!inv.contains(MEDALLION) && inv.freeSpace() > 0) {
            invAdd(inv, MEDALLION, 1)
        }
        startDialogue {
            chatPlayer(neutral, "Right then, let's give this a go.")
            chatNpcSpecific("Will", WILL_BOAT, neutral, "Well?")
            chatPlayer(neutral, "What do you make of these?")
            chatNpcSpecific("Will", WILL_BOAT, happy, "The medallion! Anne, we've found it!")
            chatPlayer(quiz, "You were looking for this?")
            invDel(inv, MEDALLION, 1)
            chatNpcSpecific(
                "Anne",
                ANNE_BOAT,
                happy,
                "That's right! And now that we've found it, I'm afraid we don't really need you anymore.",
            )
            chatPlayer(quiz, "What?")
            chatNpcSpecific(
                "Anne",
                ANNE_BOAT,
                happy,
                "Sorry, $name. If it's any consolation, you did a great job! Unfortunately, we just have to let you go.",
            )
            anim(OVERBOARD_SEQ)
            chatPlayer(sad, "Eugh...")
            chatPlayer(quiz, "Where am I?")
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
            current == STAGE_WASHED_UP -> steveFirstMeeting(npc)
            current == STAGE_TALK_TO_RIBS -> {
                startDialogue(npc) {
                    chatNpc(happy, "You should hoist your sails and go speak to Ribs instead. It was his map they looted. He's the old dog over in the corner. Avast!")
                }
                MiscOutput.hintArrowTile(player, RIBS_TILE, 0)
            }
            current == STAGE_RETURN_TO_STEVE -> steveAboutWillAndAnne(npc)
            current in STAGE_TALK_TO_JIM until STAGE_FINISH_AT_STEVE -> {
                startDialogue(npc) {
                    chatNpc(happy, "You should head to the docks and speak with Junior Jim, our local shipwright. He'll get you sorted out.")
                }
            }
            current == STAGE_FINISH_AT_STEVE -> steveAndGrogMeeting(npc)
            current == STAGE_GROG_DEPARTED -> finishQuestWithSteve(npc)
            else -> {
                startDialogue(npc) {
                    chatNpc(happy, "Yarr! What will it be?")
                }
            }
        }
    }

    private suspend fun ProtectedAccess.steveFirstMeeting(npc: Npc) {
        startDialogue(npc) {
            chatNpc(
                happy,
                "Yo ho ho and a Jolly Roger to you, me hearty! I can see from the fact that you're totally drenched from head to toe that you are a fellow scallywag sailor! The name's Steve Beanie! Pleased to meet you.",
            )
            chatPlayer(quiz, "I think I must be having some sort of fever dream... or maybe I'm dead?")
            chatNpc(
                happy,
                "Ha! Far from it, matey! Though the fever dream I can't comment on. They're rather common around here... but I assure you that it's well-nigh certainly like enough most likely not the rum doing it!",
            )
            chatPlayer(quiz, "Okay... You said words there, but I don't think they actually formed a sentence.")
            chatNpc(
                happy,
                "Ah, me wee hearty! You seem to be having quite the crisis! Thankfully, you've rigged the starboard and docked yourself at the right port! Welcome to the Pandemonium!",
            )
            chatPlayer(quiz, "Pandemonium?")
            chatNpc(happy, "Aye! To be sure! This here is the finest establishment in all the seas. Sit back! Have a drink! Let the good times, and the rum, flow!")
            chatPlayer(quiz, "If this is the Pandemonium, do you know of a pair of salvagers called Will and Anne?")
            chatNpc(angry, "Avast ye! You name a pair of pinching looting plundering seadogs!")
            chatPlayer(neutral, "I see. So you do know them. They claimed to have purchased a map here, but I'm guessing they weren't being totally honest about that...")
            chatNpc(
                angry,
                "Purchased?! Purchased?! You're pulling my leg, you scallywag! Those scurvy dogs came here and broke the one rule of the Pandemonium! That map was pilfered! Stolen!",
            )
            chatPlayer(neutral, "Well, I had quite the fun run in with them myself. They had me help them salvage an old shipwreck before throwing me overboard.")
            chatNpc(sad, "Arrr, you poor scallywag.")
            chatPlayer(neutral, "Thank you. It was the map they stole that led them to the wreck. What do you know about it?")
            chatNpc(happy, "Not a lot, I'm afraid. You should hoist your sails and go speak to Ribs instead. It was his map they looted. He's the old dog over in the corner. Avast!")
            quest.setQuestStage(this@steveFirstMeeting, STAGE_TALK_TO_RIBS)
        }
        MiscOutput.hintArrowTile(player, RIBS_TILE, 0)
    }

    private suspend fun ProtectedAccess.talkToRibs(npc: Npc) {
        MiscOutput.hintArrowReset(player)
        val current = quest.getQuestStage(player)
        if (current != STAGE_TALK_TO_RIBS) {
            startDialogue(npc) {
                chatNpc(neutral, "Beware the curse of Barnacle Barnaby, young whippersnapper.")
            }
            return
        }
        startDialogue(npc) {
            chatNpc(neutral, "Ahoy, young whippersnapper. Have you come to hear a tale from old Ribs?")
            chatPlayer(quiz, "Kind of, I guess. I was hoping you could tell me about Will and Anne, along with the map they stole.")
            chatNpc(sad, "A dark day. A very dark day. Those young fools know not what they have wrought upon themselves.")
            chatPlayer(quiz, "That being?")
            chatNpc(
                angry,
                "A curse! A curse most foul! That map marked the resting place of the Crimson Kraken! She was a deadly vessel, captained by none other than Barnacle Barnaby himself!",
            )
            chatPlayer(quiz, "Barnacle Barnaby? Who's that then?")
            chatNpc(neutral, "You have not heard the tale of Barnacle Barnaby? You have not heard of the scourge of the Unquiet Ocean?")
            chatPlayer(neutral, "No, tell me about him.")
            chatNpc(
                neutral,
                "He was a cruel and vicious pirate. Orchestrator of the Driftwood Massacre and unleasher of the Plague of Black Mists. He believed himself untouchable, but his arrogance was his undoing.",
            )
            chatNpc(
                neutral,
                "Despite the warnings of many, Barnacle Barnaby attempted to plunder the Skullhorde, but his only reward was a deadly curse. It destroyed the Crimson Kraken, condemning all on board to a watery grave.",
            )
            chatPlayer(quiz, "And you had a map leading to the wreck of the Kraken?")
            chatNpc(
                sad,
                "Aye! I purchased the map from Ulrich the Unfortunate, the sole survivor of the Kraken, but I had no intention of using it. I knew that no good would ever come from seeking the Kraken.",
            )
            chatPlayer(quiz, "Then why not destroy the map?")
            chatNpc(neutral, "And risk the wrath of Barnaby's ghost? No. Better the map be locked away, so that neither it nor the curse could harm anyone else.")
            chatPlayer(neutral, "I'm not sure I quite follow your reasoning for keeping it, but I guess it doesn't matter now. I'm afraid Will and Anne found and looted the Kraken.")
            chatNpc(sad, "I feared as much, though part of me still hoped it would not come to be. Tell me, did they find Barnaby's medallion?")
            chatPlayer(neutral, "They did. It was actually the only thing they were interested in.")
            chatNpc(angry, "Then the foul curse is now free once more. They must be stopped!")
            chatPlayer(neutral, "Well, I do have my own personal reasons for wanting Will and Anne dealt with. Maybe I could try and find them.")
            chatNpc(happy, "You are a brave soul indeed, but that is just what is needed at a time like this.")
            chatNpc(happy, "You should talk to Steve. He already put out a bounty for Will and Anne after the theft. He might have heard something about where they could have gone.")
            quest.setQuestStage(this@talkToRibs, STAGE_RETURN_TO_STEVE)
        }
        MiscOutput.hintArrowTile(player, STEVE_TILE, 0)
    }

    private suspend fun ProtectedAccess.steveAboutWillAndAnne(npc: Npc) {
        startDialogue(npc) {
            chatNpc(happy, "Yarr! What will it be?")
            chatPlayer(neutral, "About Will and Anne...")
            chatNpc(angry, "Those plundering seadogs! Did you speak to Ribs about them?")
            chatPlayer(neutral, "I did. He seems to think they might have unleashed some sort of curse.")
            chatNpc(happy, "Ah, the curse of Barnacle Barnaby! It's one of Ribs' favourite tales. Just a myth of course, but the old dog does love his stories.")
            chatPlayer(neutral, "Well, myths aside, Ribs mentioned you'd put a bounty out for Will and Anne. I'd be quite keen to track them down myself.")
            chatNpc(happy, "Yo ho ho! A mighty good decision! It's a generous bounty indeed. You don't go breaking the one rule of the Pandemonium and expect to get away with it!")
            chatPlayer(quiz, "Do you have any idea where Will and Anne might have gone?")
            chatNpc(happy, "Shiver me timbers! I'm afraid not. Old Grog said he might try and track them down. Perhaps he has an idea of where to find them.")
            chatPlayer(quiz, "And where would I find Old Grog?")
            chatNpc(happy, "Ah, the old scallywag left not that long ago, but he'll be back here before long. He enjoys a drink far too much! In the meantime, you should hoist the sails and ready your vessel!")
            chatPlayer(quiz, "But I don't have a vessel...")
            chatNpc(quiz, "What? But then how did you get here?")
            chatPlayer(quiz, "Will and Anne threw me overboard and I washed up here. I did mention this earlier...")
            chatNpc(happy, "Blistering barnacles! Well, you won't be getting far without a boat of your own. You should head to the docks and speak with Junior Jim, our local shipwright. He'll get you sorted out.")
            chatPlayer(happy, "Alright, I'll go and see him.")
            chatNpc(happy, "Jolly Roger!")
            quest.setQuestStage(this@steveAboutWillAndAnne, STAGE_TALK_TO_JIM)
        }
        MiscOutput.hintArrowTile(player, JIM_TILE, 0)
    }

    private suspend fun ProtectedAccess.talkToJuniorJim(npc: Npc) {
        MiscOutput.hintArrowReset(player)
        val current = quest.getQuestStage(player)
        when {
            current == STAGE_TALK_TO_JIM -> jimTradeCupForRaft(npc)
            current in STAGE_CARGO_TASK until STAGE_DELIVERED_CARGO -> {
                startDialogue(npc) {
                    chatNpc(happy, "Just hop on your new raft when ready. Head over to Port Sarim, grab my cargo from the ledger table on the dock, and bring it back here!")
                }
            }
            current == STAGE_DELIVERED_CARGO -> jimAfterDelivery(npc)
            else -> {
                startDialogue(npc) {
                    chatNpc(happy, "Alright, mate. Take good care of that raft!")
                }
            }
        }
    }

    private suspend fun ProtectedAccess.jimTradeCupForRaft(npc: Npc) {
        startDialogue(npc) {
            chatNpc(neutral, "Can I help you, mate?")
            chatPlayer(quiz, "Are you Junior Jim?")
            chatNpc(neutral, "That's me. What do you need then?")
            chatPlayer(neutral, "Steve said you might be able to sort me out with a boat.")
            chatNpc(quiz, "You don't have a boat?")
            chatPlayer(neutral, "No.")
            chatNpc(happy, "Ha! We've got ourselves a Billy-no-boats! Classic! Yeah, I can sort you out with a boat, but it's gonna cost you.")
            chatPlayer(quiz, "How much?")
            chatNpc(happy, "Well, what do you have?")
            chatPlayer(quiz, "Er... I do have this cup I found. Perhaps I could trade it for a boat.")
            chatNpc(happy, "Alright, let's have a gander at it.")
            objbox(OLD_CUP, "You show the cup to Junior Jim.")
            chatNpc(happy, "Hmm... Yeah, yeah, I can work with this. This old rusty cup will get you the finest raft I have!")
            chatPlayer(quiz, "Sorry, I think I must have misheard you. Did you say raft?")
            chatNpc(happy, "That's right! The best one I have!")
            chatPlayer(neutral, "I was kind of hoping for a bit more than a raft. It's not just the cup I have. I'm sure I can make up the funds to buy something bigger.")
            chatNpc(happy, "Sorry, mate, but even if you could, the raft is all I've got to hand right now. Besides, you're gonna want to build up some experience before you captain anything too big. A raft will be perfect for you.")
            chatPlayer(sad, "Okay...")
            chatNpc(happy, "Lighten up, mate. I'll have plenty more vessels in stock soon. Come back once you've got a bit more know-how and I'll be able to sort you right out.")
            chatPlayer(quiz, "But I won't get anywhere without sails!")
            chatNpc(happy, "Don't panic, you silly plonker. I ain't about to send you off on a raft with no sails. I'll sort them out for you, but I'll just need a little favour in return.")
            chatPlayer(quiz, "What favour?")
            chatNpc(happy, "I've got some cargo I need picking up from Port Sarim and bringing back here. In return for sorting you out with some sails, I'll need you to go and collect it for me.")
            chatPlayer(happy, "Thanks!")
            chatNpc(happy, "Now, hand over that cup and we can get cracking.")
            if (inv.contains(OLD_CUP)) {
                invDel(inv, OLD_CUP, 1)
            }
            objbox(OLD_CUP, "You give the cup to Junior Jim.")
            if (PlayerBoats.get(player, 1) == null) {
                val pandemonium = SailingPorts.byPortId(PANDEMONIUM_PORT_ID)
                if (pandemonium != null) {
                    PlayerBoats.add(player, 1, BoatType.Raft, pandemonium)
                }
            }
            chatNpc(happy, "Okay, looks like that's you all sorted, mate. I'd say you're now ready to set sail!")
            chatPlayer(happy, "How exciting!")
            chatNpc(happy, "Why don't you take your new raft out for a spin? You can head over to Port Sarim and collect that cargo for me. Oh, which reminds me, now that you're officially a captain, you'll need one of these.")
            if (!inv.contains(CAPTAINS_LOG_INITIAL) && !inv.contains(CAPTAINS_LOG_FULL) && inv.freeSpace() > 0) {
                invAdd(inv, CAPTAINS_LOG_INITIAL, 1)
            }
            objbox(CAPTAINS_LOG_INITIAL, "Junior Jim gives you a log book.")
            chatNpc(happy, "And that's you all ready to go, mate! Just hop on your new raft when ready. If you need help finding my cargo, just check in with the port master when you get to Port Sarim.")
            quest.setQuestStage(this@jimTradeCupForRaft, STAGE_CARGO_TASK)
        }
        MiscOutput.hintArrowTile(player, PANDEMONIUM_GANGPLANK_TILE, 0)
    }

    private suspend fun ProtectedAccess.usePortSarimLedger() {
        val current = quest.getQuestStage(player)
        if (current != STAGE_CARGO_TASK) {
            return
        }
        if (inv.contains(CARGO_CRATE)) {
            mes("You already have Junior Jim's crate of ship parts.")
            return
        }
        if (inv.freeSpace() == 0) {
            mes("You need a free inventory slot to pick up the crate.")
            return
        }
        invAdd(inv, CARGO_CRATE, 1)
        quest.setQuestStage(this, STAGE_RETURNING_CARGO)
        startDialogue {
            objbox(CARGO_CRATE, "You pick up a crate of ship parts.")
        }
        MiscOutput.hintArrowTile(player, PANDEMONIUM_GANGPLANK_TILE, 0)
    }

    private suspend fun ProtectedAccess.usePandemoniumLedger() {
        val current = quest.getQuestStage(player)
        if (current != STAGE_RETURNING_CARGO) {
            return
        }
        if (!inv.contains(CARGO_CRATE)) {
            mes("You need Junior Jim's crate of ship parts from Port Sarim.")
            return
        }
        invDel(inv, CARGO_CRATE, 1)
        statAdvance(SAILING, CARGO_DELIVERY_XP)
        quest.setQuestStage(this, STAGE_DELIVERED_CARGO)
        startDialogue {
            objbox(CARGO_CRATE, "You deliver the crate of ship parts.")
        }
        MiscOutput.hintArrowTile(player, JIM_TILE, 0)
    }

    private suspend fun ProtectedAccess.jimAfterDelivery(npc: Npc) {
        startDialogue(npc) {
            chatNpc(happy, "Alright, mate.")
            chatPlayer(neutral, "I collected your cargo and left it with the port master.")
            chatNpc(happy, "Very nice! That's us all squared up then. You ought to pop back once you've got a bit more experience with that raft. By then I should have some new vessels for sale.")
            chatPlayer(quiz, "I might just do that. Any tips on the best ways to get that experience?")
            chatNpc(happy, "To be honest, mate, I'd say one of the best things would be to take on more work like what you just did for me. A lot of ports will have a notice board where folks advertise jobs they want sorting.")
            chatPlayer(neutral, "Sounds good. Anything else?")
            chatNpc(happy, "Well, now that you're officially a big cheese captain, you might want to start charting the sea for your own records. That log book I gave you has all sorts of cracking tips on how to do so.")
            chatNpc(happy, "Oh, and while we're on about charting, I've also chucked some useful bits and bobs in your cargo hold.")
            chatNpc(happy, "First up, I've left you a couple of repair kits in there. Perfect for if you go being a numpty and end up sailing straight into a proper big storm or a big group of sharks.")
            chatNpc(happy, "The other thing in there is a spyglass. It's a proper handy charting tool that's great for getting a good look at things while out at sea.")
            chatNpc(happy, "There's a chap called Charles who used to be pretty good at the whole charting thing who might be able to help you more. You can find him down in the cave on the island.")
            chatPlayer(happy, "Great! Thanks, Jim. I'd better go check in with Steve now and see if Old Grog is back.")
            chatNpc(happy, "Don't mention it, mate.")
            if (inv.contains(CAPTAINS_LOG_INITIAL)) {
                invDel(inv, CAPTAINS_LOG_INITIAL, 1)
                invAdd(inv, CAPTAINS_LOG_FULL, 1)
            }
            if (player.vars[VARBIT_RECEIVED_REPAIR_KITS] == 0) {
                player.setVarbit(VARBIT_RECEIVED_REPAIR_KITS, 1)
                val hold = CargoHold.inventory(player, 1)
                if (hold.freeSpace() >= 2) {
                    invAdd(hold, REPAIR_KIT, 2)
                }
                if (inv.freeSpace() > 0 && !inv.contains(SPYGLASS)) {
                    invAdd(inv, SPYGLASS, 1)
                }
            }
            quest.setQuestStage(this@jimAfterDelivery, STAGE_FINISH_AT_STEVE)
        }
        MiscOutput.hintArrowTile(player, STEVE_TILE, 0)
    }

    private suspend fun ProtectedAccess.talkToOldGrog(npc: Npc) {
        val current = quest.getQuestStage(player)
        if (current == STAGE_FINISH_AT_STEVE) {
            steveAndGrogMeeting(npc)
        } else {
            startDialogue(npc) {
                chatNpc(neutral, "I've no time for layabouts.")
            }
        }
    }

    private suspend fun ProtectedAccess.steveAndGrogMeeting(npc: Npc) {
        val name = player.displayName
        startDialogue(npc) {
            chatNpc(neutral, "Is this the one?")
            chatNpc(happy, "Aye! This Jolly Roger here is pretty keen to see some justice dealt! Old Grog, meet... er...")
            chatPlayer(neutral, "$name.")
            chatNpc(happy, "$name! And $name, meet Old Grog.")
            chatPlayer(happy, "Pleased to meet you.")
            chatNpc(neutral, "Steve tells me you're keen to see Will and Anne dealt with. I'm open to sharing the bounty, but only if you have what it takes. I have no time for layabouts.")
            chatPlayer(happy, "I won't let you down!")
            chatNpc(neutral, "We'll see. I saw that raft you rocked up in. If that's all you bring to the table, then you have some work to do.")
            chatPlayer(happy, "You have my word.")
            chatNpc(neutral, "Good. Now, that's me done drinking. Time to get to work. I'll keep Steve updated on my progress, so make sure you're checking in with him. He'll let you know once I have something.")
            mesbox("Old Grog departs.")
            quest.setQuestStage(this@steveAndGrogMeeting, STAGE_GROG_DEPARTED)
        }
        finishQuestWithSteve(npc)
    }

    private suspend fun ProtectedAccess.finishQuestWithSteve(npc: Npc) {
        val name = player.displayName
        startDialogue(npc) {
            chatNpc(happy, "Yo ho ho, $name! Best you not waste time! Belay your helm and abaft your rigging! Get out there and make sure you're ready for Old Grog!")
            chatPlayer(happy, "Will do!")
            chatNpc(happy, "To help you on your way, I've got some pirate looty here for you! Sawmill coupons! Useful if you want a top vessel like mine.")
        }
        quest.setQuestStage(this, quest.maxSteps)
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
                    line(
                        "I should speak to <red>Will</red> or <red>Anne</red> on the Port Sarim docks to board their skiff, sail south to the Bay of Sarim shipwreck, and deploy the salvaging hook.",
                    )
                current == STAGE_WASHED_UP -> {
                    strike("Will and Anne betrayed me after we salvaged a medallion and shoved me overboard.")
                    line(
                        "I washed up on <red>The Pandemonium</red>. I should speak to <red>'Squawking' Steve Beanie</red>.",
                    )
                }
                current == STAGE_TALK_TO_RIBS -> {
                    strike("I spoke with Steve Beanie on The Pandemonium.")
                    line("Steve told me to speak with <red>Ribs</red>.")
                }
                current == STAGE_RETURN_TO_STEVE -> {
                    strike("Ribs told me about Barnacle Barnaby and the cursed medallion.")
                    line("I should return to <red>Steve Beanie</red>.")
                }
                current in STAGE_TALK_TO_JIM until STAGE_CARGO_TASK -> {
                    strike("Steve Beanie gave me a cup and told me to find Junior Jim.")
                    line(
                        "I should speak to <red>Junior Jim</red> at the Pandemonium docks to trade my cup for a raft.",
                    )
                }
                current == STAGE_CARGO_TASK -> {
                    strike("Junior Jim traded me a raft and gave me a captain's log.")
                    line(
                        "I should accept a courier task from the <red>Port Sarim notice board</red> and collect the cargo crate from the ledger table.",
                    )
                }
                current == STAGE_RETURNING_CARGO -> {
                    strike("I collected the cargo crate at Port Sarim.")
                    line(
                        "I should sail back to <red>The Pandemonium</red> and deliver the cargo crate to the ledger table.",
                    )
                }
                current == STAGE_DELIVERED_CARGO -> {
                    strike("I delivered the cargo crate to the Pandemonium ledger table.")
                    line("I should speak to <red>Junior Jim</red> at the Pandemonium docks.")
                }
                current >= STAGE_FINISH_AT_STEVE -> {
                    strike("Junior Jim upgraded my captain's log and gave me boat repair kits.")
                    line(
                        "I should return to <red>Steve Beanie</red> on <red>The Pandemonium</red> to complete the quest.",
                    )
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
