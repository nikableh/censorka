plugins {
    alias(libs.plugins.censorka.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

kotlin {
    android {
        namespace = "moe.nikableh.censorka.shared"
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.androidx.lifecycle.viewmodel)
            api(libs.androidx.lifecycle.viewmodel.savedstate)
            api(libs.metrox.viewmodel)
            api(libs.kotlinx.coroutines.core)
            implementation(libs.androidx.datastore.core)
            implementation(libs.androidx.datastore.core.okio)
            implementation(libs.okio)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.turbine)
            implementation(libs.okio.fakefilesystem)
        }
    }
}

tasks.withType<Test>().configureEach {
    // Read by path in the tests, so Gradle does not see it change by itself
    inputs
        .dir("src/commonTest/fixtures")
        .withPropertyName("fixtures")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // The Kotlin plugin also stores failed runs in the build cache, and allTests passes when one comes back from it
    outputs.doNotCacheIf("a failed run would be reused as a passed one") { true }
}
