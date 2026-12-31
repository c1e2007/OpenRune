package org.rsmod.content.minigames.colosseum

import dev.openrune.ServerCacheManager
import dev.openrune.definition.type.widget.IfEvent
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.aconverted.interf.IfButtonOp
import jakarta.inject.Inject
import org.rsmod.api.instances.InstanceEnterTransition
import org.rsmod.api.instances.events.InstancePlayerLeaveEvent
import org.rsmod.api.instances.events.instanceEventId
import org.rsmod.api.instances.withInstanceEnterTransition
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.script.onEvent
import org.rsmod.api.script.onGameStartup
import org.rsmod.api.script.onIfModalButton
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpNpc1
import org.rsmod.api.script.onOpNpc3
import org.rsmod.api.script.onPlayerQueue
import org.rsmod.content.interfaces.bank.tryOpenBank
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.Inventory
import org.rsmod.game.map.Direction
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

internal class ColosseumScript
@Inject
constructor(
    private val runs: ColosseumRuns,
    private val sol: ColosseumSol,
    private val rewards: ColosseumRewards,
    private val hazards: ColosseumHazards,
    private val npcRepo: NpcRepository,
    private val collision: CollisionFlagMap,
) : PluginScript() {
    private var lobbyMinimus: Npc? = null

    override fun ScriptContext.startup() {
        onGameStartup {
            spawnLobbyMinimus()
            widenEnemyReach()
        }
        onOpLoc1("loc.colosseum_entrance_outside") { goDown() }
        onOpLoc1("loc.colosseum_exit_lobby") { goUp() }
        onOpLoc1("loc.colosseum_entrance") { tunnel() }
        onOpLoc1("loc.colosseum_bank") { bankChest() }

        onOpNpc1(ColosseumNpcs.MINIMUS_LOBBY) { startDialogue(it.npc) { lobbyMinimus() } }
        onOpNpc1(ColosseumNpcs.MINIMUS_ARENA) { openIntermission() }
        onOpNpc3(ColosseumNpcs.MINIMUS_ARENA) { askToLeave(it.npc) }
        onOpLoc1("loc.colosseum_reward") { openChest() }
        onPlayerQueue(INTERMISSION_QUEUE) { openIntermission() }
        onIfModalButton(CHEST_DISCARD_ALL) { discardAll() }
        onIfModalButton(CHEST_TAKE_ALL) { takeAll(inv, bank = false) }
        onIfModalButton(CHEST_BANK_ALL) { takeAll(bank, bank = true) }
        onIfModalButton(CHEST_ITEMS) {
            when (it.op) {
                IfButtonOp.Op1 -> takeItem(it.comsub, 1)
                IfButtonOp.Op2 -> takeItem(it.comsub, 5)
                IfButtonOp.Op3 -> takeItem(it.comsub, Int.MAX_VALUE)
                IfButtonOp.Op4 -> takeItem(it.comsub, countDialog())
                IfButtonOp.Op5 -> examineItem(it.comsub)
                else -> Unit
            }
        }

        for ((index, button) in MOD_BUTTONS.withIndex()) {
            onIfModalButton(button) { selectModifier(index + 1) }
        }
        onIfModalButton(CONTINUE_BUTTON) { confirm() }

        onEvent<InstancePlayerLeaveEvent>(instanceEventId(ColosseumRuns.KEY)) {
            runs.runFor(player)?.let {
                rewards.lost(it)
                runs.end(it)
            }
            rewards.stopTransmit(player)
            player.colosseumSelected = 0
        }
    }

    private fun widenEnemyReach() {
        for (type in ColosseumNpcs.ENEMIES) {
            ServerCacheManager.getNpc(type.asRSCM(RSCMType.NPC))?.maxRange = ARENA_MAX_RANGE
        }
    }

    private fun spawnLobbyMinimus() {
        val type =
            ServerCacheManager.getNpc(ColosseumNpcs.MINIMUS_LOBBY.asRSCM(RSCMType.NPC)) ?: return
        val npc = Npc(type, Colosseum.LOBBY_MINIMUS)
        npcRepo.add(npc, Int.MAX_VALUE)
        lobbyMinimus = npc
        runs.pin(npc)
        npc.faceDirection(Direction.South)
    }

    private suspend fun ProtectedAccess.goDown() {
        withInstanceEnterTransition(InstanceEnterTransition()) {
            telejump(Colosseum.LOBBY, TeleportType.Exempt)
        }
    }

    private suspend fun ProtectedAccess.goUp() {
        withInstanceEnterTransition(InstanceEnterTransition()) {
            telejump(Colosseum.CITY, TeleportType.Exempt)
        }
    }

    private suspend fun ProtectedAccess.tunnel() {
        if (!player.colosseumIntro) {
            minimusSays(
                "Oi! Where d'you think you're going? Come and speak to me before you go wondering " +
                    "through there. You'll get yourself killed!",
            )
            return
        }
        if (player.colosseumNoWarning) {
            with(runs) { enterArena { begin(it) } }
            return
        }
        mesbox(ENTRY_WARNING)
        val choice =
            choice3(
                "Yes, I understand the risks.",
                1,
                "Yes, and don't ask again.",
                2,
                "No.",
                3,
                title = "Are you sure you wish to enter the Fortis Colosseum?",
            )
        when (choice) {
            1 -> with(runs) { enterArena { begin(it) } }
            2 -> {
                player.colosseumNoWarning = true
                with(runs) { enterArena { begin(it) } }
            }
        }
    }

    private suspend fun ProtectedAccess.bankChest() {
        if (player.colosseumGlory < Colosseum.BANK_GLORY) {
            minimusSays("Oi, get yer hands off that! It's reserved for survivors of the Colosseum.")
            mes("You do not have enough Glory to use that.")
            return
        }
        tryOpenBank()
    }

    private suspend fun ProtectedAccess.minimusSays(text: String) {
        val npc = lobbyMinimus
        if (npc == null) {
            mesbox(text)
            return
        }
        startDialogue(npc) { chatNpc(angry, text) }
    }

    private suspend fun Dialogue.lobbyMinimus() {
        chatPlayer(happy, "Hello there.")
        val first = !player.colosseumIntro
        if (first) {
            chatNpc(happy, "Welcome, Rookie.")
            chatPlayer(quiz, "What is this place?")
            chatNpc(happy, "This place...? Why, This is the great Fortis Colosseum!")
            chatNpc(
                happy,
                "Adventurers come from near and far to test their might within these walls.",
            )
            chatPlayer(happy, "That sounds exciting!")
            chatNpc(
                happy,
                "Indeed it is. If you are victorious in the Colosseum, the whole of Varlamore " +
                    "shall hear of your name.",
            )
            chatPlayer(quiz, "I imagine its quite the challenge then?")
            chatNpc(neutral, "It'll put your skills to the test alright.")
            chatPlayer(quiz, "How do I participate?")
            chatNpc(
                neutral,
                "Just head through that tunnel behind me and we'll get the show started! Make sure " +
                    "you've got everything you need. Once you're in you can't leave until the end " +
                    "of a wave!",
            )
            chatNpc(happy, "Come and ask if you have any other questions.")
            player.colosseumIntro = true
        } else {
            chatNpc(happy, "Welcome, ${player.colosseumRank}.")
        }
        while (true) {
            val topic =
                choice5(
                    if (first) "Can you tell me about modifiers?" else "Can we talk about modifiers?",
                    1,
                    if (first) "How do I get rewarded?" else "How can I get rewards?",
                    2,
                    "What is Glory?",
                    3,
                    "What do you do around here?",
                    4,
                    "Goodbye.",
                    5,
                )
            when (topic) {
                1 -> modifiersTopic()
                2 -> rewardsTopic()
                3 -> gloryTopic()
                4 -> minimusTopic()
                else -> {
                    chatPlayer(neutral, "Goodbye.")
                    chatNpc(happy, "Farewell, ${player.colosseumRank}.")
                    return
                }
            }
        }
    }

    private suspend fun Dialogue.modifiersTopic() {
        chatPlayer(quiz, "Can you tell me about modifiers?")
        chatNpc(happy, "Yes! After all, they were my idea...")
        chatPlayer(neutral, "Oh...")
        chatNpc(neutral, "Every time you complete a wave, I'll offer you a choice of three modifiers.")
        chatNpc(
            neutral,
            "Each modifier will increase the challenge for the rest of the run - So choose wisely!",
        )
        chatNpc(
            neutral,
            "Some modifiers can be offered multiple times, with the effects then growing in power!",
        )
        chatPlayer(happy, "Thanks for the heads up!")
        chatNpc(neutral, "Was there anything else?")
    }

    private suspend fun Dialogue.rewardsTopic() {
        chatPlayer(quiz, "How do I get rewarded?")
        chatNpc(
            neutral,
            "Well it's a bit different to just killing monsters and picking up items, as I'm sure " +
                "you're used to...",
        )
        chatPlayer(quiz, "How so?")
        chatNpc(
            neutral,
            "After each wave inside the Colosseum, I'll show you the rewards you have earned, as " +
                "well as what you'll earn from the next wave...",
        )
        chatNpc(
            neutral,
            "If you aren't confident that you can complete the next wave, you can claim your " +
                "existing rewards and exit early.",
        )
        chatNpc(
            neutral,
            "However, if you're confident you can beat the next wave, you can risk your whole " +
                "reward pile to get even more!",
        )
        chatNpc(
            neutral,
            "Be careful though. If you die or leave the arena before claiming your loot from me, " +
                "you will lose all of the rewards you've earned.",
        )
        chatPlayer(quiz, "So I'm guessing the higher the wave, the better the rewards?")
        chatNpc(happy, "Oh, you're good. Exactly that!")
        chatNpc(
            happy,
            "Even better - if you manage to finish all of the waves and the final challenge, then " +
                "you'll be awarded with Dizana's Quiver.",
        )
        chatNpc(
            neutral,
            "It's a handy piece of kit that you wear on your back to store extra bolts or arrows.",
        )
        chatPlayer(happy, "That does sound handy! Thanks for explaining all of that.")
        chatNpc(happy, "Anytime, ${player.colosseumRank}. Anything else?")
    }

    private suspend fun Dialogue.gloryTopic() {
        chatPlayer(quiz, "What is Glory?")
        chatNpc(neutral, "It's the measure of your progress inside the Colosseum.")
        chatNpc(neutral, "Speak to Gloria over there if you want to know the details.")
        chatPlayer(happy, "Thanks.")
    }

    private suspend fun Dialogue.minimusTopic() {
        chatPlayer(quiz, "What do you do around here?")
        chatNpc(
            neutral,
            "I'm Minimus. It's not my real name of course, but it seems to have stuck. I started " +
                "out competing here as a gladiator when I was a young'n. After that I became one " +
                "of the lanistas.",
        )
        chatPlayer(quiz, "Lanistas?")
        chatNpc(
            neutral,
            "The ones responsible for overseeing the selecting and training of the gladiators.",
        )
        chatNpc(
            neutral,
            "Eventually, the kingdom gave me the role of Colosseum Master. I still make sure to fit " +
                "some fighting in, but now I have the honor of managing the fights themselves.",
        )
        chatPlayer(quiz, "So are you not training like the rest of the gladiators?")
        chatNpc(happy, "I have no need! I'm already one of the greatest fighters to grace this arena.")
        chatPlayer(quiz, "Are you at a disadvantage because of your height?")
        chatNpc(
            angry,
            "No! How dare you even suggest that! Those spindly human bodies are unfit to go toe to " +
                "toe with a fine dwarf like myself!",
        )
        chatNpc(neutral, "Now, did you need anything else?")
    }

    private fun ProtectedAccess.begin(run: ColosseumRun) {
        resetVars(player)
        player.clearModifierTiers()
        rewards.start(run)
        val minimus =
            runs.spawn(
                run,
                ColosseumNpcs.MINIMUS_ARENA,
                run.tile(Colosseum.MINIMUS_START),
                pinned = true,
            )
        run.minimus = minimus
        run.sol =
            runs.spawn(run, ColosseumNpcs.SOL_SEATED, run.tile(Colosseum.SOL_SEAT), pinned = true)
        minimus?.say("A ${player.colosseumRank} approaches!")
        runs.tickLoop(run) { tick(it) }
    }

    private fun resetVars(player: Player) {
        player.colosseumWaveStart = 0
        player.colosseumWaveDamage = 0
        player.colosseumLastModifierGlory = 0
        player.colosseumSelected = 0
    }

    private suspend fun ProtectedAccess.openIntermission() {
        val run = runs.runFor(player) ?: return
        if (run.stage != RunStage.INTERMISSION) return
        run.offered = run.modifiers.offer(run.wave + 1, run.random)
        player.colosseumSelected = 0
        syncModifierVarbits(player, run)
        val previous = rewards.previous(player)
        val future = rewards.future(player)
        val earned = rewards.rewards(player)
        invTransmit(previous)
        invTransmit(future)
        invTransmit(earned)
        ifOpenMainModal("interface.colosseum_intermission_2")
        runClientScript(
            INTERMISSION_INIT.asRSCM(RSCMType.CLIENTSCRIPT),
            run.wave,
            run.offered.getOrNull(0)?.key ?: -1,
            run.offered.getOrNull(1)?.key ?: -1,
            run.offered.getOrNull(2)?.key ?: -1,
            run.modifiers.activeMask(),
            rewards.valueOf(previous),
            rewards.valueOf(future),
            rewards.valueOf(earned),
        )
    }

    private fun ProtectedAccess.selectModifier(choice: Int) {
        val run = runs.runFor(player) ?: return
        if (run.stage != RunStage.INTERMISSION || choice !in 1..run.offered.size) return
        player.colosseumSelected = choice
    }

    private fun ProtectedAccess.confirm() {
        val run = runs.runFor(player) ?: return
        if (run.stage != RunStage.INTERMISSION) return
        val chosen = run.offered.getOrNull(player.colosseumSelected - 1) ?: return
        run.modifiers.add(chosen)
        syncModifierVarbits(player, run)
        player.colosseumLastModifierGlory = chosen.gloryPerWave
        player.colosseumSelected = 0
        ifClose()
        run.minimus?.let { runs.remove(it) }
        run.minimus = null
        run.stage = RunStage.STARTING
        run.startingIn = Colosseum.WAVE_START_DELAY
    }

    private fun ProtectedAccess.openChest() {
        val run = runs.runFor(player) ?: return
        if (run.chest == null) return
        val earned = rewards.rewards(player)
        if (earned.isEmpty()) {
            mes("The chest appears to be empty.")
            return
        }
        player.colosseumLootOpened = true
        invTransmit(earned)
        ifOpenMainModal(CHEST_INTERFACE)
        runClientScript(CHEST_INIT.asRSCM(RSCMType.CLIENTSCRIPT), run.wave, run.modifiers.activeMask())
        ifSetEvents(CHEST_DISCARD_ALL, 0..1, IfEvent.Op1)
        ifSetEvents(CHEST_TAKE_ALL, 0..1, IfEvent.Op1)
        ifSetEvents(CHEST_BANK_ALL, 0..1, IfEvent.Op1)
        ifSetEvents(
            CHEST_ITEMS,
            0..CHEST_ITEM_SLOTS,
            IfEvent.Op1,
            IfEvent.Op2,
            IfEvent.Op3,
            IfEvent.Op4,
            IfEvent.Op5,
        )
        refreshChest()
    }

    private fun ProtectedAccess.chestRun(): ColosseumRun? =
        runs.runFor(player)?.takeIf { it.chest != null && player.ui.containsModal(CHEST_INTERFACE) }

    private fun ProtectedAccess.refreshChest() {
        runClientScript(
            CHEST_VALUE.asRSCM(RSCMType.CLIENTSCRIPT),
            rewards.valueOf(rewards.rewards(player)),
        )
    }

    private fun ProtectedAccess.takeItem(index: Int, count: Int) {
        chestRun() ?: return
        val slot = rewards.slotOf(player, index) ?: return
        if (count <= 0) return
        if (rewards.take(player, slot, count, inv, bank = false) == 0) {
            mes("You don't have enough inventory space to take any.")
        }
        refreshChest()
    }

    private fun ProtectedAccess.takeAll(into: Inventory, bank: Boolean) {
        chestRun() ?: return
        if (rewards.rewards(player).isEmpty()) {
            if (bank) mes("You have nothing to deposit.")
        } else if (rewards.takeAll(player, into, bank) == 0) {
            mes(
                if (bank) "Your bank cannot hold your items."
                else "You don't have enough space to take anything.",
            )
        }
        refreshChest()
    }

    private fun ProtectedAccess.examineItem(index: Int) {
        val slot = rewards.slotOf(player, index) ?: return
        objExamine(rewards.rewards(player), slot)
    }

    private suspend fun ProtectedAccess.discardAll() {
        chestRun() ?: return
        if (rewards.rewards(player).isEmpty()) return
        ifClose()
        val discard =
            choice2(
                "Yes, discard my rewards.",
                true,
                "No, keep my rewards.",
                false,
                title = "Are you sure? You can't get your discarded rewards back!",
            )
        val run = runs.runFor(player) ?: return
        if (run.chest == null) return
        if (!discard) {
            openChest()
            return
        }
        rewards.discard(player)
        mes("The chest empties before your eyes...")
    }

    private suspend fun ProtectedAccess.askToLeave(minimus: Npc) {
        val run = runs.runFor(player) ?: return
        if (run.stage != RunStage.INTERMISSION && run.stage != RunStage.FINISHED) return
        val early = run.stage == RunStage.INTERMISSION && run.wave > 0
        if (!early) {
            val sure =
                choice2("Yes.", true, "No.", false, title = "Are you sure you wish to leave?")
            if (sure) with(runs) { leaveArena() }
            return
        }
        var leave = false
        startDialogue(minimus) {
            chatNpc(
                neutral,
                "Leaving now will forfeit your run, with you only being rewarded the items you " +
                    "have earned so far.",
            )
            leave =
                choice2("Yes.", true, "No.", false, title = "Are you sure you wish to leave early?")
            if (!leave) chatPlayer(neutral, "On second thoughts, I'd better stay.")
        }
        if (!leave || runs.runFor(player) !== run || run.stage != RunStage.INTERMISSION) return
        rewards.finishRun(run)
        val byChest = run.minimus ?: return
        startDialogue(byChest) {
            chatNpc(
                neutral,
                "It was a valiant effort, ${player.colosseumRank}. I've popped all your earned " +
                    "rewards into that chest over there. You can retrieve them from it when ready.",
            )
        }
    }

    private fun syncModifierVarbits(player: Player, run: ColosseumRun) {
        for (modifier in ColosseumModifier.entries) {
            player.setModifierTier(modifier, run.modifiers.tier(modifier))
        }
    }

    private fun tick(run: ColosseumRun) {
        when (run.stage) {
            RunStage.STARTING -> {
                run.startingIn--
                if (run.startingIn <= 0) startWave(run)
            }
            RunStage.WAVE -> waveTick(run)
            RunStage.INTERMISSION -> intermissionTick(run)
            else -> Unit
        }
    }

    private fun startWave(run: ColosseumRun) {
        val player = runs.playerOf(run) ?: return
        val wave = run.wave + 1
        run.stage = RunStage.WAVE
        run.waveTicks = 0
        run.reinforced = false
        run.waveDamage = 0
        run.hitByEnemy = false
        ColosseumEffects.resetDoom(run, player)
        if (wave > player.colosseumHighestWave) player.colosseumHighestWave = wave
        player.colosseumWaveDamage = 0
        if (wave < Colosseum.FINAL_WAVE) {
            player.mes("<col=ef1020>Wave: $wave</col>")
        }
        if (wave == Colosseum.FINAL_WAVE) {
            sol.begin(run)
            return
        }
        val types = ColosseumWaves.startingNpcs(wave, run.modifiers, run.random)
        for (spawn in ColosseumWaves.placeWave(types, run.playerTile(player), run.random)) {
            spawnEnemy(run, spawn)
        }
        hazards.waveStarted(run)
    }

    private fun spawnEnemy(run: ColosseumRun, spawn: WaveSpawn) {
        val npc = runs.spawn(run, spawn.type, run.tile(spawn.x, spawn.z)) ?: return
        run.npcs += npc
        runs.engage(run, npc)
    }

    private fun waveTick(run: ColosseumRun) {
        val player = runs.playerOf(run) ?: return
        run.waveTicks++
        if (run.fight != null) {
            sol.tick(run)
            sol.tendSand(run)
            return
        }
        val fallen = run.npcs.filter { it.hitpoints <= 0 || !it.isSlotAssigned }
        run.npcs.removeAll(fallen.toSet())
        for (npc in fallen) hazards.enemyDied(run, npc)
        for (npc in run.npcs) {
            if (runs.needsTarget(run, npc)) runs.engage(run, npc)
        }
        hazards.tick(run)
        sol.tendSand(run)
        if (run.npcs.isEmpty()) {
            completeWave(run)
            return
        }
        if (!run.reinforced && run.waveTicks >= Colosseum.REINFORCEMENT_TICKS) {
            run.reinforced = true
            val types = ColosseumWaves.reinforcements(run.wave + 1, run.modifiers)
            for (
                spawn in ColosseumWaves.placeReinforcements(
                    types,
                    run.playerTile(player),
                    run.random,
                )
            ) {
                spawnEnemy(run, spawn)
            }
        }
    }

    private fun completeWave(run: ColosseumRun) {
        val player = runs.playerOf(run) ?: return
        run.wave++
        run.totalTicks += run.waveTicks
        hazards.waveEnded(run)
        rewards.waveCompleted(run)
        run.stage = RunStage.INTERMISSION
        player.colosseumWavesCompleted = player.colosseumWavesCompleted + 1
        player.mes(
            "Wave ${run.wave} completed! Wave duration: <col=ef1020>${run.secondsString(run.waveTicks)}</col>",
        )
        run.minimusIn = Colosseum.INTERMISSION_DELAY
    }

    private fun intermissionTick(run: ColosseumRun) {
        if (run.minimusIn <= 0) return
        run.minimusIn--
        if (run.minimusIn > 0) return
        val player = runs.playerOf(run) ?: return
        if (run.minimus == null) {
            val minimus =
                runs.spawn(run, ColosseumNpcs.MINIMUS_ARENA, minimusTile(player), pinned = true)
            minimus?.anim(MINIMUS_SPAWN_ANIM)
            run.minimus = minimus
        }
        player.strongQueue(INTERMISSION_QUEUE, 1)
    }

    private fun minimusTile(player: Player): CoordGrid {
        val at = player.coords
        return MINIMUS_OFFSETS.map { (dx, dz) -> at.translate(dx, dz) }.firstOrNull(::isFree)
            ?: at.translate(0, 1)
    }

    private fun isFree(tile: CoordGrid): Boolean =
        collision[tile.x, tile.z, tile.level] and BLOCKED_FLAGS == 0

    private companion object {
        const val INTERMISSION_INIT = "clientscript.[clientscript,colosseum_intermission_2_init]"
        const val INTERMISSION_QUEUE = "queue.colosseum_intermission"
        const val MINIMUS_SPAWN_ANIM = "seq.npc_human_ready_spawn"
        const val ARENA_MAX_RANGE = 40
        const val CHEST_INTERFACE = "interface.colosseum_reward_chest_2"
        const val CHEST_INIT = "clientscript.[clientscript,colosseum_reward_chest_2_init]"
        const val CHEST_VALUE = "clientscript.[clientscript,script4929]"
        const val CHEST_DISCARD_ALL = "component.colosseum_reward_chest_2:tab_content_2_button_1"
        const val CHEST_TAKE_ALL = "component.colosseum_reward_chest_2:tab_content_2_button_2"
        const val CHEST_BANK_ALL = "component.colosseum_reward_chest_2:tab_content_2_button_3"
        const val CHEST_ITEMS = "component.colosseum_reward_chest_2:tab_content_2_content"
        const val CHEST_ITEM_SLOTS = 30
        val MINIMUS_OFFSETS = listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0)
        const val BLOCKED_FLAGS =
            CollisionFlag.LOC or
                CollisionFlag.BLOCK_WALK or
                CollisionFlag.BLOCK_NPCS or
                CollisionFlag.BLOCK_PLAYERS
        const val CONTINUE_BUTTON = "component.colosseum_intermission_2:right_button"
        val MOD_BUTTONS =
            listOf(
                "component.colosseum_intermission_2:mod_button_1",
                "component.colosseum_intermission_2:mod_button_2",
                "component.colosseum_intermission_2:mod_button_3",
            )
        const val ENTRY_WARNING =
            "You are about to enter the Fortis Colosseum. Within, you will face<br>multiple " +
                "waves of <col=b30000>deadly foes</col>. Dying at any point is <col=b30000>not " +
                "considered a<br><col=b30000>safe death</col>. Apart from between waves, there is " +
                "no exit within the<br>Colosseum, but teleporting out is allowed."
    }
}
