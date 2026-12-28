plugins {
    `kotlin-dsl`
}

group = "moe.nikableh.censorka.buildlogic"

kotlin {
    jvmToolchain(
        libs.versions.jvmTarget
            .get()
            .toInt(),
    )
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.compiler.gradlePlugin)
    compileOnly(libs.metro.gradlePlugin)
    compileOnly(libs.spotless.gradlePlugin)
    compileOnly(libs.roborazzi.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id =
                libs.plugins.censorka.android.application
                    .get()
                    .pluginId
            implementationClass = "AndroidApplicationConventionPlugin"
        }
        register("androidBenchmark") {
            id =
                libs.plugins.censorka.android.benchmark
                    .get()
                    .pluginId
            implementationClass = "AndroidBenchmarkConventionPlugin"
        }
        register("androidCompose") {
            id =
                libs.plugins.censorka.android.compose
                    .get()
                    .pluginId
            implementationClass = "AndroidComposeConventionPlugin"
        }
        register("kmpLibrary") {
            id =
                libs.plugins.censorka.kmp.library
                    .get()
                    .pluginId
            implementationClass = "KmpLibraryConventionPlugin"
        }
        register("quality") {
            id =
                libs.plugins.censorka.quality
                    .get()
                    .pluginId
            implementationClass = "QualityConventionPlugin"
        }
        register("androidScreenshots") {
            id =
                libs.plugins.censorka.android.screenshots
                    .get()
                    .pluginId
            implementationClass = "AndroidScreenshotsConventionPlugin"
        }
        register("manifestCheck") {
            id =
                libs.plugins.censorka.manifest.check
                    .get()
                    .pluginId
            implementationClass = "ManifestCheckConventionPlugin"
        }
        register("launcherShortcuts") {
            id =
                libs.plugins.censorka.launcher.shortcuts
                    .get()
                    .pluginId
            implementationClass = "LauncherShortcutsConventionPlugin"
        }
    }
}
