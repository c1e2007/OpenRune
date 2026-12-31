package org.rsmod.content.minigames.colosseum

import org.rsmod.plugin.module.PluginModule

class ColosseumModule : PluginModule() {
    override fun bind() {
        bindInstance<ColosseumRuns>()
        bindInstance<ColosseumRewards>()
        bindInstance<ColosseumEnemies>()
        bindInstance<ColosseumHazards>()
        bindInstance<ColosseumSol>()
    }
}
