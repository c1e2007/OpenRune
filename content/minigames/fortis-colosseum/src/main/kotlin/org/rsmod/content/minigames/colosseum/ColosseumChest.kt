package org.rsmod.content.minigames.colosseum

import org.rsmod.api.invtx.invTransfer
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.Inventory

public object ColosseumChest {
    public fun slotOf(chest: Inventory, index: Int): Int? {
        var seen = 0
        for (slot in chest.indices) {
            if (chest[slot] == null) continue
            if (seen == index) return slot
            seen++
        }
        return null
    }

    public fun take(
        player: Player,
        chest: Inventory,
        slot: Int,
        count: Int,
        into: Inventory,
        bank: Boolean,
    ): Int {
        val before = chest[slot]?.count ?: return 0
        val wanted = minOf(count, before)
        if (wanted <= 0) return 0
        player.invTransfer(chest, slot, wanted, into, strict = false, uncert = bank)
        return before - (chest[slot]?.count ?: 0)
    }

    public fun takeAll(player: Player, chest: Inventory, into: Inventory, bank: Boolean): Int {
        var moved = 0
        for (slot in chest.indices) {
            val obj = chest[slot] ?: continue
            moved += take(player, chest, slot, obj.count, into, bank)
        }
        return moved
    }
}
