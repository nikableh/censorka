import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register
import javax.xml.parsers.DocumentBuilderFactory

class ManifestCheckConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            extensions.configure<ApplicationAndroidComponentsExtension> {
                onVariants(selector().withBuildType("release")) { variant ->
                    val name = variant.name.replaceFirstChar { it.uppercase() }
                    val check =
                        tasks.register<ForbiddenPermissionCheckTask>("check${name}ManifestPermissions") {
                            group = "verification"
                            description = "Fails if the merged ${variant.name} manifest requests a forbidden permission."
                            mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
                            forbidden.set(setOf("android.permission.INTERNET"))
                            report.set(layout.buildDirectory.file("reports/manifest-permissions/${variant.name}.txt"))
                        }
                    tasks.named("check") { dependsOn(check) }
                }
            }
        }
}

@CacheableTask
abstract class ForbiddenPermissionCheckTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:Input
    abstract val forbidden: SetProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun run() {
        val document =
            DocumentBuilderFactory
                .newInstance()
                .apply { isNamespaceAware = true }
                .newDocumentBuilder()
                .parse(mergedManifest.get().asFile)
        val androidNs = "http://schemas.android.com/apk/res/android"
        val requested =
            listOf("uses-permission", "uses-permission-sdk-23").flatMap { tag ->
                val nodes = document.getElementsByTagName(tag)
                (0 until nodes.length).map {
                    nodes
                        .item(it)
                        .attributes
                        .getNamedItemNS(androidNs, "name")
                        .nodeValue
                }
            }
        val found = requested.filter { it in forbidden.get() }.sorted()
        val reportFile = report.get().asFile
        reportFile.writeText(requested.sorted().joinToString(separator = "\n", postfix = "\n"))
        if (found.isNotEmpty()) {
            throw GradleException(
                "The merged manifest requests ${found.joinToString()}. Censorka works offline and must not. " +
                    "See ${mergedManifest.get().asFile} and docs/architecture.md, \"Play and F-Droid\".",
            )
        }
    }
}
