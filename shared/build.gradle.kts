plugins {
    alias(libs.plugins.censorka.kmp.library)
    alias(libs.plugins.metro)
}

kotlin {
    android {
        namespace = "moe.nikableh.censorka.shared"
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.androidx.lifecycle.viewmodel)
            api(libs.metrox.viewmodel)
            api(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.turbine)
        }
    }
}
