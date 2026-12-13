plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.jetbrains.compose) apply false
    alias(libs.plugins.compose.compiler) apply false
}

tasks.register("test") {
    group = "verification"
    description = "Runs tests across all subprojects"
    dependsOn(subprojects.mapNotNull { it.tasks.findByName("allTests") ?: it.tasks.findByName("test") ?: it.tasks.findByName("jvmTest") })
}

tasks.register("check") {
    group = "verification"
    description = "Runs static analysis and verification across all subprojects"
    dependsOn(subprojects.mapNotNull { it.tasks.findByName("check") })
}

