package org.rsmod.content.raids.tfa.raid.encounter.moia

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.rsmod.api.npc.hit.NpcHitpointsFloorHook
import org.rsmod.game.entity.Npc
import org.rsmod.game.hit.Hit

internal val MOIA_ID by lazy { "npc.tfa_moia".asRSCM(RSCMType.NPC) }

/** Keeps Moia at 1 hp so the fight loop, not the hit, decides when she dies. */
internal class MoiaHpFloor : NpcHitpointsFloorHook {
    override fun floor(npc: Npc, hit: Hit): Int = if (npc.visType.id == MOIA_ID) 1 else 0
}
