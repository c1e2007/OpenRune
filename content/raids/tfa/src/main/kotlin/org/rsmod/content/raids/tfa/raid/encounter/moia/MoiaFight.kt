package org.rsmod.content.raids.tfa.raid.encounter.moia

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import kotlin.math.min
import org.rsmod.api.bossbar.plugin.BossHpBarScript
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.config.refs.done.hitmark_groups
import org.rsmod.api.instances.InstanceSession
import org.rsmod.api.player.hit.queueHit
import org.rsmod.api.player.hit.queueImpactHit
import org.rsmod.api.player.midiSong
import org.rsmod.api.player.output.mes
import org.rsmod.api.table.TfaMoiaScalingRow
import org.rsmod.content.raids.tfa.raid.TfaFight
import org.rsmod.content.raids.tfa.raid.TfaRoomCleared
import org.rsmod.events.EventBus
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.util.PathingEntityCommon
import org.rsmod.game.hit.HitType
import org.rsmod.game.map.Direction
import org.rsmod.game.proj.ProjAnim
import org.rsmod.map.CoordGrid

/**
 * One Moia room. She has no AI of her own: a once-a-tick loop drives her daggers, orbs, teleports,
 * smoke spell, the move to the middle at a third health, the chants and her minions.
 */
internal class MoiaFight(
    override val session: InstanceSession,
    val centre: CoordGrid,
    private val deps: BossDeps,
    private val hpBar: BossHpBarScript,
    private val events: EventBus,
) : TfaFight {
    private enum class Phase {
        Waiting,
        Outside,
        Moving,
        Middle,
        Dying,
        Done,
    }

    private class Minion(val npc: Npc, var nextAttack: Int, var empowered: Boolean = false)

    lateinit var boss: Npc
        private set

    private var phase = Phase.Waiting
    private var startedAt = 0
    private var endedAt: Int? = null
    private var tick = 0
    private val minions = ArrayList<Minion>()
    private val barOpened = HashSet<Player>()
    private val infected = HashSet<Player>()

    private var nextAttack = 0
    private var attacksLeft = 0
    private var blockEnds = 0
    private var orbNext = false
    private var atWest = true
    private var middleAttacks = 0
    private var nextChant = 0
    private var chants = 0
    private var scalingRow = 0

    override val elapsedTicks: Int?
        get() = if (phase == Phase.Waiting) null else (endedAt ?: deps.mapClock.cycle) - startedAt

    override val finished: Boolean
        get() = endedAt != null

    fun contains(tile: CoordGrid): Boolean =
        tile.level == centre.level &&
            tile.x in centre.x - ROOM_REACH..centre.x + ROOM_REACH &&
            tile.z in centre.z - ROOM_REACH..centre.z + ROOM_REACH

    fun fighters(): List<Player> = MoiaArena.players(centre, deps.playerList)

    fun arenaEntry(): CoordGrid = centre.translate(MoiaArena.ARENA_ENTRY_DX, 0)

    fun dispose() {
        clearMinions()
        if (::boss.isInitialized && boss.isSlotAssigned) deps.npcRepo.del(boss, Int.MAX_VALUE)
    }

    fun ready(player: Player) {
        if (phase != Phase.Waiting) return
        phase = Phase.Outside
        startedAt = deps.mapClock.cycle
        scalingRow = session.occupants.size.coerceIn(MIN_SCALING, MAX_SCALING) - MIN_SCALING
        player.mes("Challenge started: Moia.")
        for (fighter in fighters()) fighter.midiSong(MUSIC)
        loop()
    }

    private fun loop() {
        deps.worldQueues.add(1) {
            if (finished || phase == Phase.Dying) return@add
            tick++
            step()
            loop()
        }
    }

    private fun step() {
        if (tick == APPEAR_TICK) appear()
        if (tick == FIRST_MINIONS_TICK) spawnMinions(MoiaArena.OPENING_MINIONS)
        if (!::boss.isInitialized || !boss.isSlotAssigned) return
        if (boss.hitpoints <= 1) {
            die()
            return
        }
        updateBar()
        stepMinions()
        if (tick > FIRST_MINIONS_TICK && (tick - REINFORCE_FIRST) % REINFORCE_PERIOD == 0) {
            val count = deps.random.of(1, 2)
            spawnMinions(MoiaArena.REINFORCE_TILES.take(count))
        }
        when (phase) {
            Phase.Outside -> stepOutside()
            Phase.Middle -> stepMiddle()
            else -> Unit
        }
    }

    private fun appear() {
        val npc = Npc(BOSS, MoiaArena.tile(centre, MoiaArena.SPAWN_WEST))
        npc.respawnDir = Direction.East
        npc.respawns = false
        deps.npcRepo.add(npc, Int.MAX_VALUE)
        val hp = scaling().moia
        npc.baseHitpointsLvl = hp
        npc.hitpoints = hp
        npc.spotanim(TELEPORT_IN)
        boss = npc
        nextAttack = FIRST_ATTACK_TICK
        attacksLeft = OPENING_BLOCK
    }

    private fun scaling(): TfaMoiaScalingRow = TfaMoiaScalingRow.getRow(SCALING_ROWS[scalingRow])

    // ---- phase 1: daggers from outside the fence ----------------------------------------------

    private fun stepOutside() {
        if (boss.hitpoints.toLong() * 100 <= boss.baseHitpointsLvl.toLong() * MOVE_PERCENT) {
            moveToMiddle()
            return
        }
        if (tick < nextAttack) return
        nextAttack = tick + ATTACK_RATE
        if (attacksLeft > 0) {
            attacksLeft--
            attack()
            return
        }
        attacksLeft = deps.random.of(SHORT_BLOCK, SHORT_BLOCK + 1)
        if (blockEnds++ % 3 == 2) smoke() else teleport()
    }

    private fun attack() {
        if (orbNext) {
            orbNext = false
            orb()
        } else {
            daggers()
        }
    }

    private fun teleport() {
        boss.anim("seq.moia_teleport01")
        boss.spotanim(TELEPORT_OUT)
        sound(TELEPORT_SOUND)
        atWest = !atWest
        val dest = if (atWest) MoiaArena.SPAWN_WEST else MoiaArena.SPAWN_NORTH
        deps.worldQueues.add(1) {
            if (phase != Phase.Outside || !boss.isSlotAssigned) return@add
            PathingEntityCommon.telejump(boss, deps.collision, MoiaArena.tile(centre, dest))
            boss.spotanim(TELEPORT_IN)
            orb()
        }
    }

    private fun daggers() {
        boss.anim("seq.moia_projectile_attack01")
        sound(WHOOSHES[deps.random.of(WHOOSHES.size)], delay = WHOOSH_DELAY)
        for (player in fighters()) {
            boss.facePlayer(player)
            throwAt(player, DAGGER_PROJECTILE, DAGGER_END)
            val damage = deps.random.of(0, MoiaArena.DAGGER_MAX)
            player.queueHit(boss, 1, HitType.Ranged, damage, deps.playerHitModifier)
        }
    }

    private fun orb() {
        boss.anim("seq.moia_projectile_attack01")
        sound(CAST_SOUND)
        for (player in fighters()) {
            val delay = deps.random.of(ORB_DELAY, ORB_DELAY + 1)
            throwAt(player, ORB_PROJECTILE, delay * CYCLES_PER_TICK - ORB_EARLY)
            val damage = deps.random.of(0, MoiaArena.ORB_MAX)
            player.queueImpactHit(boss, delay, HitType.Magic, damage, deps.playerHitModifier)
            player.spotanim(ORB_IMPACT, delay = delay * CYCLES_PER_TICK)
        }
    }

    private fun throwAt(player: Player, spot: String, endTime: Int) {
        val dagger = spot == DAGGER_PROJECTILE
        deps.worldRepo.projAnim(
            ProjAnim(
                spotanim = spot.asRSCM(RSCMType.SPOTANIM),
                startHeight = THROW_HEIGHT,
                endHeight = TARGET_HEIGHT,
                startTime = if (dagger) DAGGER_START else ORB_START,
                endTime = endTime,
                angle = if (dagger) DAGGER_CURVE else ORB_CURVE,
                progress = 0,
                sourceIndex = boss.slotId + 1,
                targetIndex = -(player.slotId + 1),
                startCoord = boss.coords.translate(boss.size / 2, boss.size / 2),
                endCoord = player.coords,
            )
        )
    }

    private fun smoke() {
        val target = fighters().randomOrNull() ?: return
        orbNext = false
        boss.anim("seq.moia_dagger_attack01")
        boss.spotanim("spotanim.moia_infect_spotanim")
        throwAt(target, "spotanim.moia_infect_attack_projanim", SMOKE_CYCLES)
        target.mes("<col=ef1020>Moia casts a smoke spell, targeting you!</col>")
        if (!infected.add(target)) return
        deps.worldQueues.add(INFECT_AFTER) {
            if (!stillFighting(target)) return@add
            target.mes("<col=ef1020>You are infected!</col>")
            target.mes("You have been poisoned!")
        }
        val heavyFirst = deps.random.of(2) == 0
        repeat(INFECT_HITS) { hit ->
            deps.worldQueues.add(INFECT_AFTER + INFECT_PERIOD * (hit + 1) - INFECT_PERIOD / 2) {
                if (stillFighting(target)) {
                    poisonHit(target, if (heavyFirst && hit % 2 == 1) INFECT_HEAVY else INFECT_LIGHT)
                }
            }
        }
        deps.worldQueues.add(INFECT_AFTER + INFECT_LENGTH) {
            infected.remove(target)
            if (stillFighting(target)) target.mes("<col=ef1020>You are no longer infected.</col>")
        }
    }

    private fun stillFighting(player: Player): Boolean =
        !finished && phase != Phase.Dying && player in fighters()

    private fun poisonHit(player: Player, damage: Int) {
        player.queueHit(
            boss,
            1,
            HitType.Typeless,
            damage,
            deps.playerHitModifier,
            hitmark_groups.poison_damage,
        )
    }

    // ---- phase 2: the middle and the chants ----------------------------------------------------

    private fun moveToMiddle() {
        phase = Phase.Moving
        boss.say("Cease this futile resistance!")
        boss.spotanim(TELEPORT_OUT)
        sound(TELEPORT_SOUND)
        boss.ignoreCombatInteractions = true
        hide(true)
        spawnMinions(MoiaArena.REINFORCE_TILES.take(deps.random.of(1, 2)))
        deps.worldQueues.add(MOVE_TICKS) {
            if (finished || !boss.isSlotAssigned) return@add
            PathingEntityCommon.telejump(
                boss,
                deps.collision,
                MoiaArena.tile(centre, MoiaArena.MIDDLE),
            )
            hide(false)
            boss.ignoreCombatInteractions = false
            boss.spotanim(TELEPORT_IN)
            phase = Phase.Middle
            nextChant = tick + FIRST_CHANT_AFTER
            nextAttack = nextChant + ATTACK_RATE
        }
    }

    private fun hide(hidden: Boolean) {
        val alpha = if (hidden) TRANSPARENT else 0
        boss.infoProtocol.setTransparency(0, CYCLES_PER_TICK, alpha, alpha, true)
    }

    private fun stepMiddle() {
        if (tick >= nextChant) {
            chant()
            nextChant = tick + if (chants % 2 == 1) FIRST_CHANT_GAP else SECOND_CHANT_GAP
            nextAttack = tick + ATTACK_RATE
            middleAttacks = 0
            return
        }
        if (tick < nextAttack) return
        nextAttack = tick + ATTACK_RATE
        if (++middleAttacks == ORB_SLOT) orb() else daggers()
    }

    private fun chant() {
        boss.anim("seq.moia_chant01")
        detonate()
        if (chants++ == 0) {
            boss.say("Useless corpses... Give me your strength!")
        } else {
            boss.say("Again!")
            spawnMinions(MoiaArena.CHANT_MINIONS.shuffled().take(CHANT_SPAWN))
        }
        sound(CHARGE_SOUND)
        for (minion in minions) {
            minion.empowered = true
            minion.npc.spotanim("spotanim.moia_minion_empower_in_spotanim_01", delay = 30)
            minion.npc.spotanim(
                "spotanim.moia_minion_empower_spotanim_01",
                delay = 120,
                slot = 1,
            )
        }
    }

    // Guess: the recordings never let a minion live to see the next chant.
    private fun detonate() {
        val ready = minions.filter { it.empowered && it.npc.isSlotAssigned && it.npc.hitpoints > 0 }
        if (ready.isEmpty()) return
        val damage = min(MoiaArena.DETONATE_CAP, ready.size * MoiaArena.DETONATE_PER_MINION)
        sound(DETONATE_SOUND)
        for (player in fighters()) {
            player.spotanim("spotanim.moia_chant_player_explode")
            player.queueHit(boss, 1, HitType.Typeless, damage, deps.playerHitModifier)
        }
        for (minion in ready) {
            minions.remove(minion)
            deps.npcRepo.del(minion.npc, Int.MAX_VALUE)
        }
    }

    // ---- minions ------------------------------------------------------------------------------

    private fun spawnMinions(tiles: List<Pair<Int, Int>>) {
        val hp = scaling().minion
        for (offset in tiles) {
            if (minions.size >= MAX_MINIONS) return
            val npc = Npc(MINION, MoiaArena.tile(centre, offset))
            npc.respawns = false
            deps.npcRepo.add(npc, Int.MAX_VALUE)
            npc.baseHitpointsLvl = hp
            npc.hitpoints = hp
            npc.spotanim("spotanim.vfx_mahjarrat_human_teleport_shadow_quick")
            minions += Minion(npc, tick + deps.random.of(2, MoiaArena.MINION_ATTACK_RATE))
        }
    }

    private fun stepMinions() {
        minions.removeAll { !it.npc.isSlotAssigned || it.npc.hitpoints <= 0 }
        val players = fighters()
        if (players.isEmpty()) return
        for (minion in minions) {
            val npc = minion.npc
            if (deps.random.of(WALK_ONE_IN) == 0) {
                val x = deps.random.of(-MoiaArena.HALF, MoiaArena.HALF)
                val z = deps.random.of(-MoiaArena.HALF, MoiaArena.HALF)
                npc.walk(centre.translate(x, z))
            }
            if (tick < minion.nextAttack) continue
            val target =
                players
                    .filter { npc.coords.chebyshevDistance(it.coords) <= MoiaArena.MINION_RANGE }
                    .randomOrNull() ?: continue
            minion.nextAttack = tick + MoiaArena.MINION_ATTACK_RATE
            npc.facePlayer(target)
            npc.anim("seq.moia_minion_attack")
            val damage = deps.random.of(0, MoiaArena.MINION_MAX)
            target.queueHit(npc, 1, HitType.Ranged, damage, deps.playerHitModifier)
            if (deps.random.of(MoiaArena.MINION_POISON_ONE_IN) == 0) {
                poisonHit(target, MoiaArena.MINION_POISON)
            }
        }
    }

    private fun clearMinions() {
        for (minion in minions) {
            if (minion.npc.isSlotAssigned) deps.npcRepo.del(minion.npc, Int.MAX_VALUE)
        }
        minions.clear()
    }

    // ---- death and the bar --------------------------------------------------------------------

    private fun die() {
        phase = Phase.Dying
        boss.ignoreCombatInteractions = true
        boss.say("Hmph!")
        boss.anim("seq.moia_death01")
        boss.spotanim("spotanim.moia_teleport_death_spotanim")
        clearMinions()
        fighters().forEach(hpBar::onDeathClose)
        deps.worldQueues.add(COMPLETE_AFTER) { complete() }
    }

    private fun complete() {
        if (finished) return
        endedAt = deps.mapClock.cycle
        phase = Phase.Done
        if (boss.isSlotAssigned) deps.npcRepo.del(boss, Int.MAX_VALUE)
        events.publish(TfaRoomCleared(session.id, "moia"))
    }

    fun onHit() {
        sound(DEFEND_SOUND)
        updateBar()
    }

    private fun updateBar() {
        val hp = if (boss.hitpoints <= 1) 0 else boss.hitpoints
        for (player in fighters()) {
            if (barOpened.add(player)) hpBar.onOpen(player, boss)
            hpBar.onUpdate(player, boss, hp, boss.baseHitpointsLvl)
        }
    }

    fun setHealthPercent(percent: Int): Boolean {
        if (!::boss.isInitialized || !boss.isSlotAssigned) return false
        boss.hitpoints = maxOf(1, (boss.baseHitpointsLvl.toLong() * percent / 100).toInt())
        updateBar()
        return true
    }

    private fun sound(name: String, delay: Int = 0) {
        val at = if (::boss.isInitialized) boss.coords else centre
        deps.worldRepo.soundArea(at, name, delay = delay, radius = SOUND_RADIUS)
    }

    private companion object {
        const val BOSS = "npc.tfa_moia"
        const val MINION = "npc.tfa_moia_minion"
        const val MUSIC = "midi.tfa_moia_combat"

        const val TELEPORT_OUT = "spotanim.moia_teleport_spotanim"
        const val TELEPORT_IN = "spotanim.moia_teleport_in_spotanim"
        const val DAGGER_PROJECTILE = "spotanim.moia_dagger"
        const val ORB_PROJECTILE = "spotanim.moia_dagger_magic"
        const val ORB_IMPACT = "spotanim.moia_dagger_magic_impact"

        const val DEFEND_SOUND = "synth.tfa_moia_defend_vox"
        const val CAST_SOUND = "synth.tfa_moia_attack_magic_cast_dagger"
        const val TELEPORT_SOUND = "synth.tfa_moia_tele_smoke_01"
        const val CHARGE_SOUND = "synth.tfa_moia_minion_chant_charge"
        const val DETONATE_SOUND = "synth.tfa_moia_minion_chant_detonate"
        val WHOOSHES =
            listOf(
                "synth.tfa_moia_proj_whoosh_01",
                "synth.tfa_moia_proj_whoosh_02",
                "synth.tfa_moia_proj_whoosh_03",
            )

        val SCALING_ROWS =
            listOf(
                "dbrow.tfa_moia_scaling_2",
                "dbrow.tfa_moia_scaling_3",
                "dbrow.tfa_moia_scaling_4",
                "dbrow.tfa_moia_scaling_5",
                "dbrow.tfa_moia_scaling_6",
                "dbrow.tfa_moia_scaling_7",
                "dbrow.tfa_moia_scaling_8",
            )

        const val MIN_SCALING = 2
        const val MAX_SCALING = 8
        const val ROOM_REACH = 32
        const val SOUND_RADIUS = 31
        const val CYCLES_PER_TICK = 30
        const val TRANSPARENT = 255

        const val APPEAR_TICK = 3
        const val FIRST_MINIONS_TICK = 6
        const val FIRST_ATTACK_TICK = 8
        const val ATTACK_RATE = 5
        const val OPENING_BLOCK = 4
        const val SHORT_BLOCK = 3
        const val REINFORCE_FIRST = 23
        const val REINFORCE_PERIOD = 30
        const val MAX_MINIONS = 24
        const val WALK_ONE_IN = 5

        const val MOVE_PERCENT = 33
        const val MOVE_TICKS = 10
        const val FIRST_CHANT_AFTER = 2
        const val FIRST_CHANT_GAP = 41
        const val SECOND_CHANT_GAP = 39
        const val CHANT_SPAWN = 6
        const val ORB_SLOT = 5

        const val THROW_HEIGHT = 340
        const val TARGET_HEIGHT = 95
        const val DAGGER_START = 10
        const val DAGGER_END = 30
        const val DAGGER_CURVE = 135
        const val ORB_START = 15
        const val ORB_CURVE = 16
        const val ORB_DELAY = 6
        const val ORB_EARLY = 15
        const val WHOOSH_DELAY = 40

        const val SMOKE_CYCLES = 100
        const val INFECT_AFTER = 4
        const val INFECT_HITS = 4
        const val INFECT_PERIOD = 8
        const val INFECT_LENGTH = 27
        const val INFECT_LIGHT = 2
        const val INFECT_HEAVY = 5
        const val COMPLETE_AFTER = 5
    }
}
