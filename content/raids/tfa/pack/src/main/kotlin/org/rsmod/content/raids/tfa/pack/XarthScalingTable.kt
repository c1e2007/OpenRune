package org.rsmod.content.raids.tfa.pack

import dev.openrune.definition.dbtables.dbTable
import dev.openrune.definition.util.VarType

object XarthScalingTable {

    const val XARTH = 0

    private val ROWS =
        mapOf(
            "dbrow.tfa_xarth_scaling_2" to 2600,
            "dbrow.tfa_xarth_scaling_3" to 3770,
            "dbrow.tfa_xarth_scaling_4" to 4860,
            "dbrow.tfa_xarth_scaling_5" to 5950,
            "dbrow.tfa_xarth_scaling_6" to 7050,
            "dbrow.tfa_xarth_scaling_7" to 8140,
            "dbrow.tfa_xarth_scaling_8" to 9230,
        )

    fun scaling() =
        dbTable("dbtable.tfa_xarth_scaling", serverOnly = true) {
            column("xarth", XARTH, VarType.INT)
            for ((rowName, hp) in ROWS) {
                row(rowName) { column(XARTH, hp) }
            }
        }
}
