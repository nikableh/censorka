import com.android.build.api.variant.HostTestBuilder

plugins {
    alias(libs.plugins.censorka.android.application)
    alias(libs.plugins.censorka.android.compose)
    alias(libs.plugins.censorka.android.screenshots)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
    alias(libs.plugins.androidx.baselineprofile)
}

// The commit shown on About. A source archive without .git still builds.
val gitCommit =
    providers
        .exec {
            commandLine("git", "rev-parse", "--short=8", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText
        .map { it.trim().ifEmpty { "unknown" } }

val devIdSuffix = ".dev"

android {
    namespace = "moe.nikableh.censorka"

    defaultConfig {
        applicationId = "moe.nikableh.censorka"
        versionCode = 2
        versionName = "1.1.0"
        buildConfigField("String", "COMMIT", "\"${gitCommit.get()}\"")
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        // Without a key the release build stays unsigned, as F-Droid's own build of it is. See docs/releasing.md
        providers.environmentVariable("CENSORKA_KEYSTORE_FILE").orNull?.let { keystore ->
            create("release") {
                storeFile = file(keystore)
                storePassword = providers.environmentVariable("CENSORKA_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("CENSORKA_KEY_ALIAS").get()
                // A PKCS12 keystore has one password for the store and the key
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = devIdSuffix
        }
        release {
            optimization {
                enable = true
            }
            signingConfig = signingConfigs.findByName("release")
        }
        // The release build under its own id and the debug key, so it installs beside the store's
        create("dev") {
            initWith(getByName("release"))
            applicationIdSuffix = devIdSuffix
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    // The debug build is the same app on a device as the dev build, with the same name and icon
    sourceSets.getByName("debug").res.directories += "src/dev/res"

    dependenciesInfo {
        // F-Droid's scanner reports this block. Play reads it from the bundle
        includeInApk = false
    }

    bundle {
        // All languages in every install, so picking one in the app works offline
        language {
            enableSplit = false
        }
    }

    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "ru", "uk", "sr", "b+sr+Latn")
    }
}

androidComponents {
    // The release build's tests cover the same code
    beforeVariants(selector().withBuildType("dev")) { it.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.enable = false }
    // The Baseline Profile is recorded on the release build only, so its plugin's copies of dev have no use
    listOf("nonMinifiedDev", "benchmarkDev").forEach { twin ->
        beforeVariants(selector().withBuildType(twin)) { it.enable = false }
    }
}

baselineProfile {
    // One committed profile for every build, so a release build needs no device
    mergeIntoMain = true
    saveInSrc = true
    automaticGenerationDuringBuild = false
    dexLayoutOptimization = true
}

dependencies {
    baselineProfile(projects.baselineprofile)

    implementation(projects.shared)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.metrox.viewmodel.compose)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.navigationevent.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.kotlinx.serialization.core)

    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.okio)
}

tasks.withType<Test>().configureEach {
    // Read by path in the tests, so Gradle does not see it change by itself
    inputs
        .file("../docs/theme-tokens.json")
        .withPropertyName("themeTokens")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
