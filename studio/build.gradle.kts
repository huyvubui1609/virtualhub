plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    sourceSets {
        main {
            kotlin.srcDirs("src/jvmMain/kotlin", "src/main/kotlin")
            resources.srcDirs("src/jvmMain/resources", "src/main/resources")
        }
        test {
            kotlin.srcDirs("src/jvmTest/kotlin", "src/test/kotlin")
            resources.srcDirs("src/jvmTest/resources", "src/test/resources")
        }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.foundation)
    implementation(compose.ui)
    implementation(compose.components.resources)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.jmdns)

    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
}

compose.desktop {
    application {
        mainClass = "com.virtualhub.studio.MainKt"
        nativeDistributions {
            targetFormats(
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Exe
            )
            packageName = "VirtualHubStudio"
            packageVersion = "0.1.0"
        }
    }
}
