package org.rsmod.content.raids.tfa.pack

import dev.openrune.definition.dbtables.dbTable
import dev.openrune.definition.util.VarType

object MoiaScalingTable {

    const val MOIA = 0
    const val MINION = 1

    // 2-4 players come from kill recordings; 5-8 are guesses from Ezekiel's table x 0.633.
    private val ROWS =
        listOf(
            Triple("dbrow.tfa_moia_scaling_2", 1900, 95),
            Triple("dbrow.tfa_moia_scaling_3", 2760, 135),
            Triple("dbrow.tfa_moia_scaling_4", 3550, 170),
            Triple("dbrow.tfa_moia_scaling_5", 4350, 210),
            Triple("dbrow.tfa_moia_scaling_6", 5150, 250),
            Triple("dbrow.tfa_moia_scaling_7", 5950, 285),
            Triple("dbrow.tfa_moia_scaling_8", 6750, 325),
        )

    fun scaling() =
        dbTable("dbtable.tfa_moia_scaling", serverOnly = true) {
            column("moia", MOIA, VarType.INT)
            column("minion", MINION, VarType.INT)
            for ((rowName, moia, minion) in ROWS) {
                row(rowName) {
                    column(MOIA, moia)
                    column(MINION, minion)
                }
            }
        }
}
