import com.android.build.api.dsl.TestExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

class AndroidBenchmarkConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("com.android.test")
            pluginManager.apply("androidx.baselineprofile")
            pluginManager.apply("censorka.quality")

            extensions.configure<TestExtension> {
                compileSdk {
                    version =
                        release(libs.intVersion("compileSdk")) {
                            minorApiLevel = libs.intVersion("compileSdkMinor")
                        }
                }
                defaultConfig {
                    minSdk = libs.intVersion("minSdk")
                    targetSdk = libs.intVersion("targetSdk")
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                }
            }

            extensions.configure<KotlinAndroidProjectExtension> {
                jvmToolchain(libs.intVersion("jvmTarget"))
            }
        }
}
