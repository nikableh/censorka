import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

class KmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            pluginManager.apply("com.android.kotlin.multiplatform.library")
            pluginManager.apply("com.android.lint")
            pluginManager.apply("censorka.quality")

            extensions.configure<KotlinMultiplatformExtension> {
                jvmToolchain(libs.intVersion("jvmTarget"))

                extensions.configure<KotlinMultiplatformAndroidLibraryTarget> {
                    compileSdk {
                        version =
                            release(libs.intVersion("compileSdk")) {
                                minorApiLevel = libs.intVersion("compileSdkMinor")
                            }
                    }
                    minSdk = libs.intVersion("minSdk")
                    withHostTest {}
                    lint { configureLint(this) }
                }

                sourceSets.getByName("commonTest").dependencies {
                    implementation(kotlin("test"))
                }
            }
        }
}
