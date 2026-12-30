package org.rsmod.content.raids.tfa.raid.encounter.guardian

import org.rsmod.game.loc.LocInfo
import org.rsmod.game.hit.HitType
import org.rsmod.api.player.hit.queueHit
import dev.openrune.rscm.RSCMType
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.ServerCacheManager
import dev.openrune.types.MoveRestrict
import dev.openrune.types.NpcMode
import org.rsmod.api.bossbar.plugin.BossHpBarScript
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.bosses.runtime.BossExtensionRegistry
import org.rsmod.api.bosses.runtime.adoptOwnedNpc
import org.rsmod.api.bosses.runtime.runAbility
import org.rsmod.api.instances.InstanceSession
import org.rsmod.api.npc.apPlayer2
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.player.midiSong
import org.rsmod.api.player.output.mes
import org.rsmod.api.table.TfaGuardianScalingRow
import org.rsmod.content.raids.tfa.raid.TfaFight
import org.rsmod.content.raids.tfa.raid.TfaRoomCleared
import org.rsmod.content.raids.tfa.raid.encounter.guardian.GuardianVarns.BATTERY_HIT
import org.rsmod.content.raids.tfa.raid.encounter.guardian.GuardianVarns.BATTERY_HP
import org.rsmod.content.raids.tfa.raid.encounter.guardian.GuardianVarns.ENRAGED
import org.rsmod.content.raids.tfa.raid.encounter.guardian.GuardianVarns.GROUND_MAX
import org.rsmod.content.raids.tfa.raid.encounter.guardian.GuardianVarns.HEALTH
import org.rsmod.content.raids.tfa.raid.encounter.guardian.GuardianVarns.LANDINGS
import org.rsmod.content.raids.tfa.raid.encounter.guardian.GuardianVarns.SHIELD_MAX
import org.rsmod.events.EventBus
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.map.Direction
import org.rsmod.map.CoordGrid

/**
 * One Archive Guardian room: the boss, its four batteries and everything the fight keeps between
 * ticks. Its handlers register on a [BossExtensionRegistry] bound to the boss, so the shared spec
 * reaches this room's state and no other's.
 */
internal class GuardianFight(
    override val session: InstanceSession,
    val origin: CoordGrid,
    sharedDeps: BossDeps,
    private val hpBar: BossHpBarScript,
    private val interactions: AiPlayerInteractions,
    private val events: EventBus,
) : TfaFight {
    private val scope = BossExtensionRegistry()
    private val deps = sharedDeps.withExtensions(scope)
    private val registry = sharedDeps.extensionRegistry

    lateinit var boss: Npc
        private set

    val batteries = mutableListOf<Npc>()
    val breaking = HashSet<Npc>()

    private val barOpened = HashSet<Player>()
    private var started = false
    private var startedAt = 0
    private var endedAt: Int? = null

    private var exit: LocInfo? = null

    override val elapsedTicks: Int?
        get() = if (started) (endedAt ?: deps.mapClock.cycle) - startedAt else null

    override val finished: Boolean
        get() = endedAt != null

    fun contains(tile: CoordGrid): Boolean = GuardianArena.contains(origin, tile)

    fun fighters(): List<Player> = GuardianArena.players(origin, deps.playerList)

    fun open(): List<Npc> {
        scope.register("guardian.bar") { refreshBar() }
        scope.register("guardian.beam") { beam() }
        scope.register("guardian.runlock") { it.target.runEnergy = 0 }
        scope.register("guardian.complete") { complete() }
        scope.register("guardian.dead") {
            boss.mode = NpcMode.None
            boss.clearInteraction()
        }

        val npc = Npc(START, origin)
        npc.respawnDir = Direction.South
        npc.moveRestrict = MoveRestrict.NoMove
        deps.npcRepo.add(npc, Int.MAX_VALUE)
        registry.bind(npc, scope)
        boss = npc

        for ((dx, dz) in GuardianArena.BATTERY_OFFSETS) {
            val battery = Npc(BATTERY_INACTIVE, origin.translate(dx, dz))
            battery.moveRestrict = MoveRestrict.NoMove
            battery.ignoreCombatInteractions = true
            deps.npcRepo.add(battery, Int.MAX_VALUE)
            deps.adoptOwnedNpc(npc, battery)
            batteries += battery
        }
        scheduleIdleSpot()
        return listOf(npc) + batteries
    }

    fun dispose() {
        registry.unbind(boss)
        if (boss.isSlotAssigned) deps.npcRepo.del(boss, Int.MAX_VALUE)
        for (battery in batteries) if (battery.isSlotAssigned) deps.npcRepo.del(battery, Int.MAX_VALUE)
    }

    private fun scheduleIdleSpot() {
        deps.worldQueues.add(IDLE_SPOT_INTERVAL) {
            if (started || !boss.isSlotAssigned) return@add
            boss.spotanim("spotanim.vfx_guardian_spawn_idle_spotanim01")
            scheduleIdleSpot()
        }
    }

    fun ready(player: Player) {
        if (started || !boss.isSlotAssigned) return
        started = true
        startedAt = deps.mapClock.cycle
        val size = session.occupants.size.coerceIn(MIN_SCALING, MAX_SCALING)
        val scaling = TfaGuardianScalingRow.getRow(GUARDIAN_SCALING_ROWS[size - MIN_SCALING])
        boss.vars[SHIELD_MAX] = scaling.shield
        boss.vars[GROUND_MAX] = scaling.ground
        boss.vars[HEALTH] = scaling.ground
        boss.vars[BATTERY_HP] = scaling.battery
        boss.vars[BATTERY_HIT] = scaling.shield * BATTERY_SHIELD_PERCENT / 100
        boss.vars[LANDINGS] = 0
        boss.vars[ENRAGED] = 0

        boss.apRangeOverride = GuardianArena.REACH
        boss.apRequiresLineOfSight = false
        boss.apPlayer2(player, interactions)
        closeExit()
        deps.runAbility(boss, player, "wake")
        player.mes("Challenge started: Archive Guardian.")
    }

    /** The enraged beam hits everyone, splitting its damage between them. */
    private fun beam() {
        val targets = fighters()
        if (targets.isEmpty()) return
        val damage = (BEAM_DAMAGE + targets.size / 2) / targets.size
        for (player in targets) {
            player.queueHit(boss, 1, HitType.Typeless, damage, deps.playerHitModifier)
        }
    }

    /** The south passageway is gone for as long as the fight lasts. */
    private fun closeExit() {
        val type = ServerCacheManager.getObject(EXIT_LOC.asRSCM(RSCMType.LOC)) ?: return
        val loc = deps.locRepo.findExact(origin.translate(EXIT_DX, EXIT_DZ), type) ?: return
        if (deps.locRepo.del(loc, Int.MAX_VALUE)) exit = loc
    }

    private fun openExit() {
        exit?.let { deps.locRepo.add(it, Int.MAX_VALUE) }
        exit = null
    }

    fun refreshBar() {
        for (player in fighters()) {
            if (barOpened.add(player)) hpBar.onOpen(player, boss) else hpBar.onRecolour(player, boss)
            pushHp(player)
        }
    }

    fun updateBar() {
        for (player in fighters()) pushHp(player)
    }

    private fun pushHp(player: Player) {
        val depleted = boss.hitpoints <= 1
        hpBar.onUpdate(player, boss, if (depleted) 0 else boss.hitpoints, boss.baseHitpointsLvl)
    }

    fun forceSpecial(player: Player): Boolean {
        if (!started || !boss.isSlotAssigned) return false
        deps.runAbility(boss, player, "special")
        return true
    }

    fun setHealthPercent(percent: Int): Boolean {
        if (!started || !boss.isSlotAssigned) return false
        boss.hitpoints = maxOf(1, (boss.baseHitpointsLvl.toLong() * percent / 100).toInt())
        updateBar()
        return true
    }

    private fun complete() {
        if (finished) return
        val now = deps.mapClock.cycle
        endedAt = now
        openExit()
        val fighters = fighters()
        playVictorySong(VICTORY_SONG_TICKS)
        deps.worldQueues.add(HUD_FADE_DELAY) {
            for (fighter in fighters) hpBar.fadeOut(fighter)
            deps.worldQueues.add(HUD_HIDE_DELAY) { fighters.forEach(hpBar::onDeathClose) }
        }
        events.publish(TfaRoomCleared(session.id, "guardian"))
        deps.worldQueues.add(ALLIANCE_DELAY) { spawnAlliance() }
    }

    private fun playVictorySong(remaining: Int) {
        for (fighter in fighters()) fighter.midiSong(VICTORY_SONG, fadeOutSpeed = VICTORY_FADE_OUT)
        if (remaining > 1) deps.worldQueues.add(1) { playVictorySong(remaining - 1) }
    }

    private fun spawnAlliance() {
        if (!boss.isSlotAssigned) return
        for ((index, type) in ALLIANCE.withIndex()) {
            val dx = ALLIANCE_DX + index % ALLIANCE_COLUMNS
            val dz = ALLIANCE_DZ + index / ALLIANCE_COLUMNS
            val npc = Npc(type, origin.translate(dx, dz))
            deps.npcRepo.add(npc, ALLIANCE_LIFETIME)
            npc.walk(origin.translate(dx, ALLIANCE_WALK_DZ))
        }
    }

    private companion object {
        const val START = "npc.tfa_guardian_start"
        const val BATTERY_INACTIVE = "npc.tfa_guardian_battery_inactive"
        const val MIN_SCALING = 2
        const val BEAM_DAMAGE = 43
        const val EXIT_LOC = "loc.tfa_exit_large"
        const val EXIT_DX = 2
        const val EXIT_DZ = -27
        const val MAX_SCALING = 8

        private val GUARDIAN_SCALING_ROWS =
            listOf(
                "dbrow.tfa_guardian_scaling_2",
                "dbrow.tfa_guardian_scaling_3",
                "dbrow.tfa_guardian_scaling_4",
                "dbrow.tfa_guardian_scaling_5",
                "dbrow.tfa_guardian_scaling_6",
                "dbrow.tfa_guardian_scaling_7",
                "dbrow.tfa_guardian_scaling_8",
            )

        const val BATTERY_SHIELD_PERCENT = 40
        const val IDLE_SPOT_INTERVAL = 3
        const val VICTORY_SONG = "midi.silence"
        const val VICTORY_SONG_TICKS = 18
        const val VICTORY_FADE_OUT = 50
        val ALLIANCE =
            listOf(
                "npc.armacus_selles_postguardian",
                "npc.alliance_guardian_of_armadyl_3",
                "npc.alliance_guardian_of_armadyl_4",
                "npc.alliance_guardian_of_armadyl_5",
                "npc.alliance_guardian_of_armadyl_6",
            )
        const val ALLIANCE_DELAY = 8
        const val ALLIANCE_LIFETIME = 600
        const val ALLIANCE_DX = 1
        const val ALLIANCE_DZ = -24
        const val ALLIANCE_COLUMNS = 3
        const val ALLIANCE_WALK_DZ = -10
        const val HUD_FADE_DELAY = 11
        const val HUD_HIDE_DELAY = 4
    }
}
