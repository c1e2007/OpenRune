package org.rsmod.content.raids.tfa.pack

import dev.openrune.definition.dbtables.dbTable
import dev.openrune.definition.util.VarType

object BorkScalingTable {

    const val BORK = 0
    const val SMORK = 1

    private val ROWS =
        mapOf(
            "dbrow.tfa_bork_scaling_2" to (1650 to 650),
            "dbrow.tfa_bork_scaling_3" to (2400 to 950),
            "dbrow.tfa_bork_scaling_4" to (3090 to 1220),
            "dbrow.tfa_bork_scaling_5" to (3780 to 1490),
            "dbrow.tfa_bork_scaling_6" to (4470 to 1780),
            "dbrow.tfa_bork_scaling_7" to (5170 to 2050),
            "dbrow.tfa_bork_scaling_8" to (5860 to 2320),
        )

    fun scaling() =
        dbTable("dbtable.tfa_bork_scaling", serverOnly = true) {
            column("bork", BORK, VarType.INT)
            column("smork", SMORK, VarType.INT)
            for ((rowName, hp) in ROWS) {
                row(rowName) {
                    column(BORK, hp.first)
                    column(SMORK, hp.second)
                }
            }
        }
}
