package org.rsmod.content.raids.tfa.pack

import dev.openrune.definition.dbtables.dbTable
import dev.openrune.definition.util.VarType

object EzekielScalingTable {

    const val EZEKIEL = 0

    // 5 players is captured (6,870); 2-4 follow Dreadnoth's ratios from the cache's 3,000 (tsps).
    // 6-8 extend the 4->5 step of 1,260 per player (unverified).
    private val ROWS =
        mapOf(
            "dbrow.tfa_ezekiel_scaling_2" to 3000,
            "dbrow.tfa_ezekiel_scaling_3" to 4360,
            "dbrow.tfa_ezekiel_scaling_4" to 5610,
            "dbrow.tfa_ezekiel_scaling_5" to 6870,
            "dbrow.tfa_ezekiel_scaling_6" to 8130,
            "dbrow.tfa_ezekiel_scaling_7" to 9390,
            "dbrow.tfa_ezekiel_scaling_8" to 10650,
        )

    fun scaling() =
        dbTable("dbtable.tfa_ezekiel_scaling", serverOnly = true) {
            column("ezekiel", EZEKIEL, VarType.INT)
            for ((rowName, hp) in ROWS) {
                row(rowName) { column(EZEKIEL, hp) }
            }
        }
}
