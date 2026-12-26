plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
}

// The solver is shared: the JVM target serves the Android app, the JS target the web app (see web/).
kotlin {
    jvm {
        compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        testRuns["test"].executionTask.configure { useJUnitPlatform() }
    }
    // Tests run on Node.js; the web app bundles the solver for the browser itself.
    js {
        nodejs()
    }

    sourceSets {
        // For the community bullet database's bundle format (Bullets.kt).
        commonMain.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
