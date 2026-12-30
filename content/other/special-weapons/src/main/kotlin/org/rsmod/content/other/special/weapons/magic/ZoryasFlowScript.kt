package org.rsmod.content.other.special.weapons.magic

import org.rsmod.api.player.hook.PlayerPostTickHook
import org.rsmod.api.player.vars.intVarp
import org.rsmod.api.script.onPlayerSoftTimer
import org.rsmod.game.entity.Player
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

private var Player.stacks by intVarp(ZoryasFlow.STACKS)

class ZoryasFlowScript : PluginScript(), PlayerPostTickHook {
    override fun ScriptContext.startup() {
        onPlayerSoftTimer(ZoryasFlow.TIMER) { player.clearFlow() }
    }

    override fun onPostTick(player: Player) {
        if (player.pendingTelejump && ZoryasFlow.stored(player) > 0) {
            player.clearFlow()
        }
    }

    private fun Player.clearFlow() {
        stacks = 0
        clearSoftTimer(ZoryasFlow.TIMER)
    }
}
