package org.rsmod.content.raids.tfa.pack

import dev.openrune.definition.dbtables.dbTable
import dev.openrune.definition.util.VarType

object BorkScalingTable {

    const val BORK = 0
    const val SMORK = 1

    private val ROWS =
        mapOf(
            "dbrow.tfa_bork_scaling_2" to (1500 to 600),
            "dbrow.tfa_bork_scaling_3" to (2180 to 870),
            "dbrow.tfa_bork_scaling_4" to (2810 to 1120),
            "dbrow.tfa_bork_scaling_5" to (3440 to 1370),
            "dbrow.tfa_bork_scaling_6" to (4070 to 1630),
            "dbrow.tfa_bork_scaling_7" to (4700 to 1880),
            "dbrow.tfa_bork_scaling_8" to (5330 to 2130),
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
