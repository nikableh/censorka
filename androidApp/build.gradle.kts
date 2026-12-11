plugins {
    alias(libs.plugins.censorka.android.application)
    alias(libs.plugins.censorka.android.compose)
    alias(libs.plugins.metro)
}

android {
    namespace = "moe.nikableh.censorka"

    defaultConfig {
        applicationId = "moe.nikableh.censorka"
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        debug {
            if (providers.gradleProperty("censorka.debugSuffix").orNull.toBoolean()) {
                applicationIdSuffix = ".debug"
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
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.metrox.viewmodel.compose)
}
