import com.diffplug.gradle.spotless.SpotlessExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class QualityConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            pluginManager.apply("com.diffplug.spotless")
            pluginManager.apply("com.autonomousapps.dependency-analysis")

            val ktlintVersion = libs.version("ktlint")
            val composeRules = libs.library("compose-rules-ktlint").get().toString()
            // The root project also formats the included build-logic, which has no Spotless of its own
            val isRoot = this == rootProject

            extensions.configure<SpotlessExtension> {
                kotlin {
                    if (isRoot) {
                        target("build-logic/convention/src/**/*.kt")
                        ktlint(ktlintVersion)
                    } else {
                        target("src/**/*.kt")
                        ktlint(ktlintVersion)
                            .setEditorConfigPath(rootProject.file(".editorconfig"))
                            .customRuleSets(listOf(composeRules))
                    }
                }
                kotlinGradle {
                    if (isRoot) target("*.gradle.kts", "build-logic/**/*.gradle.kts") else target("*.gradle.kts")
                    ktlint(ktlintVersion)
                }
            }
        }
}
