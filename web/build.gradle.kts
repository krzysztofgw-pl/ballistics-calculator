plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
}

// The web app (PWA): the same solver compiled to JavaScript, with a plain DOM UI.
// `./gradlew :web:jsBrowserDistribution` writes the site to web/build/dist/js/productionExecutable.
kotlin {
    js {
        browser {
            commonWebpackConfig { outputFileName = "app.js" }
            // No browser tests: the solver is tested on Node.js in :core. Without a
            // test task Karma and its plugins stay out of the npm dependencies.
            testTask { enabled = false }
        }
        binaries.executable()
    }

    sourceSets {
        jsMain.dependencies {
            implementation(project(":core"))
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            // The map (MapScreen.kt): not bundled into app.js, its dist files are served beside it (below) and loaded
            // only when the map opens.
            implementation(npm("maplibre-gl", "5.24.2"))
            // Imported offline map packs (OfflineMaps.kt), served and loaded beside MapLibre.
            implementation(npm("pmtiles", "4.5.0"))
        }
    }
}

// The community bullet database snapshot the Android app ships (tools/update-bullets.sh), served beside app.js.
tasks.named<Copy>("jsProcessResources") {
    from(rootProject.file("app/src/main/resources/bullets.json"))
    // The same label glyphs as the Android app's own map styles.
    from(rootProject.file("app/src/main/assets/glyphs")) { into("glyphs") }
    // MapLibre GL JS (BSD-3-Clause), loaded by MapScreen.kt on demand.
    dependsOn(":kotlinNpmInstall")
    from(rootProject.layout.buildDirectory.dir("js/node_modules/maplibre-gl/dist")) {
        include("maplibre-gl.js", "maplibre-gl.css", "LICENSE.txt")
        into("maplibre")
    }
    // PMTiles (BSD-3-Clause), the reader of the imported offline map packs.
    from(rootProject.layout.buildDirectory.dir("js/node_modules/pmtiles/dist")) {
        include("pmtiles.js")
        into("maplibre")
    }
}
