import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("com.android.application")
            pluginManager.apply("censorka.quality")
            pluginManager.apply("censorka.manifest.check")
            pluginManager.apply("censorka.launcher.shortcuts")

            extensions.configure<ApplicationExtension> {
                compileSdk {
                    version =
                        release(libs.intVersion("compileSdk")) {
                            minorApiLevel = libs.intVersion("compileSdkMinor")
                        }
                }
                defaultConfig {
                    minSdk = libs.intVersion("minSdk")
                    targetSdk = libs.intVersion("targetSdk")
                }
                lint {
                    checkDependencies = true
                    // The generated shortcuts.xml is the only user of the shortcut icons and labels
                    checkGeneratedSources = true
                    configureLint(this)
                }
            }

            extensions.configure<KotlinAndroidProjectExtension> {
                jvmToolchain(libs.intVersion("jvmTarget"))
            }
        }
}
