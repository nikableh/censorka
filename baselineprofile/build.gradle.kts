plugins {
    alias(libs.plugins.censorka.android.benchmark)
}

android {
    namespace = "moe.nikableh.censorka.baselineprofile"
    targetProjectPath = ":androidApp"
}

dependencies {
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.test.junit)
    implementation(libs.androidx.uiautomator)
    implementation(libs.junit)
}
