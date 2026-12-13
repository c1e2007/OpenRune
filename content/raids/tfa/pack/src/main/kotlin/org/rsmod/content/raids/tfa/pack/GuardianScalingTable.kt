package org.rsmod.content.raids.tfa.pack

import dev.openrune.definition.dbtables.dbTable
import dev.openrune.definition.util.VarType

object GuardianScalingTable {

    const val SHIELD = 0
    const val GROUND = 1
    const val BATTERY = 2

    private class Scaling(val rowName: String, val shield: Int, val ground: Int, val battery: Int)

    private val ROWS =
        listOf(
            Scaling("dbrow.tfa_guardian_scaling_2", 550, 1100, 180),
            Scaling("dbrow.tfa_guardian_scaling_3", 800, 1600, 250),
            Scaling("dbrow.tfa_guardian_scaling_4", 1030, 2060, 330),
            Scaling("dbrow.tfa_guardian_scaling_5", 1260, 2520, 400),
            Scaling("dbrow.tfa_guardian_scaling_6", 1490, 2980, 470),
            Scaling("dbrow.tfa_guardian_scaling_7", 1720, 3440, 540),
            Scaling("dbrow.tfa_guardian_scaling_8", 1950, 3910, 610),
        )

    fun scaling() =
        dbTable("dbtable.tfa_guardian_scaling", serverOnly = true) {
            column("shield", SHIELD, VarType.INT)
            column("ground", GROUND, VarType.INT)
            column("battery", BATTERY, VarType.INT)
            for (entry in ROWS) {
                row(entry.rowName) {
                    column(SHIELD, entry.shield)
                    column(GROUND, entry.ground)
                    column(BATTERY, entry.battery)
                }
            }
        }
}
