package org.rsmod.content.raids.tfa.raid.encounter.moia

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.script.onAiApPlayer2
import org.rsmod.api.script.onAiOpPlayer2
import org.rsmod.api.script.onNpcHit
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/** [MoiaFight] does all the attacking, so the engine's own retaliation is switched off. */
class MoiaBoss @Inject constructor(private val fights: MoiaEncounter) : PluginScript() {
    override fun ScriptContext.startup() {
        for (name in listOf("npc.tfa_moia", "npc.tfa_moia_minion")) {
            val type = ServerCacheManager.getNpc(name.asRSCM(RSCMType.NPC)) ?: continue
            onAiOpPlayer2(type) {}
            onAiApPlayer2(type) {}
        }
        val moia = ServerCacheManager.getNpc("npc.tfa_moia".asRSCM(RSCMType.NPC)) ?: return
        onNpcHit(moia) { fights.of(npc)?.onHit() }
    }
}
