plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.jetbrains.compose) apply false
    alias(libs.plugins.compose.compiler) apply false
}

tasks.register("test") {
    group = "verification"
    description = "Runs tests across all subprojects"
}

subprojects {
    afterEvaluate {
        val testTasks = tasks.matching { it.name in listOf("allTests", "test", "jvmTest", "testDebugUnitTest") }
        rootProject.tasks.named("test") {
            dependsOn(testTasks)
        }
    }
}

tasks.register("check") {
    group = "verification"
    description = "Runs static analysis and verification across all subprojects"
    dependsOn(subprojects.mapNotNull { it.tasks.findByName("check") })
}

