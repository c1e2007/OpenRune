package org.rsmod.content.raids.tfa.pack

import dev.openrune.definition.dbtables.dbTable
import dev.openrune.definition.util.VarType

object DreadnothScalingTable {

    const val HP = 0

    private val ROWS =
        mapOf(
            "dbrow.tfa_dreadnoth_scaling_2" to 2100,
            "dbrow.tfa_dreadnoth_scaling_3" to 3050,
            "dbrow.tfa_dreadnoth_scaling_4" to 3930,
            "dbrow.tfa_dreadnoth_scaling_5" to 4810,
            "dbrow.tfa_dreadnoth_scaling_6" to 5690,
            "dbrow.tfa_dreadnoth_scaling_7" to 6580,
            "dbrow.tfa_dreadnoth_scaling_8" to 7460,
        )

    fun scaling() =
        dbTable("dbtable.tfa_dreadnoth_scaling", serverOnly = true) {
            column("hp", HP, VarType.INT)
            for ((rowName, hp) in ROWS) {
                row(rowName) { column(HP, hp) }
            }
        }
}
