plugins {
    alias(libs.plugins.censorka.android.application)
    alias(libs.plugins.censorka.android.compose)
    alias(libs.plugins.censorka.android.screenshots)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

// The commit shown on About. A source archive without .git still builds.
val gitCommit =
    providers
        .exec {
            commandLine("git", "rev-parse", "--short=8", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText
        .map { it.trim().ifEmpty { "unknown" } }

android {
    namespace = "moe.nikableh.censorka"

    defaultConfig {
        applicationId = "moe.nikableh.censorka"
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "COMMIT", "\"${gitCommit.get()}\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            if (providers.gradleProperty("censorka.debugSuffix").orNull.toBoolean()) {
                applicationIdSuffix = ".debug"
            }
        }
        release {
            optimization {
                enable = true
            }
        }
    }

    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "ru", "uk", "sr", "b+sr+Latn")
    }
}

dependencies {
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
    implementation(libs.kotlinx.serialization.core)

    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.okio)
}
