plugins {
    id("base-conventions")
    id("game-cache-test-conventions")
    id("integration-test-suite")
}

dependencies {
    implementation(projects.api.combat.combatManager)
    implementation(projects.api.death)
    implementation(projects.api.mechanics.toxins)
    implementation(projects.api.repo)
    implementation(projects.api.specials)
    implementation(projects.api.weapons)
    implementation(projects.api.combat.combatWeapon)
    implementation(projects.api.attr)
    implementation(projects.api.player)
    implementation(projects.engine.game)
    implementation(projects.engine.map)

    integrationImplementation(projects.api.objCharges)
    integrationImplementation(projects.api.player)
    integrationImplementation(projects.api.repo)
    integrationImplementation(projects.engine.game)
}
