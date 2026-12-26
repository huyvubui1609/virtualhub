plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm()

    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "VirtualHubCore"
            isStatic = true
        }
    }
    sourceSets {
        commonMain.dependencies {
            // Zero external dependencies - pure Kotlin standard library
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
