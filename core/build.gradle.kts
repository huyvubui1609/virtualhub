plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm()
    
    sourceSets {
        commonMain.dependencies {
            // Zero external dependencies - pure Kotlin standard library
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
