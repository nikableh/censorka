import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register

/**
 * Writes `res/xml/shortcuts.xml` from `src/main/shortcuts.xml` for each variant. The system reads that file without
 * the app's resources and the manifest's placeholders, so a build with an id suffix needs its own copy.
 */
class LauncherShortcutsConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) =
        with(target) {
            extensions.configure<ApplicationAndroidComponentsExtension> {
                onVariants { variant ->
                    val name = variant.name.replaceFirstChar { it.uppercase() }
                    val generate =
                        tasks.register<GenerateLauncherShortcutsTask>("generate${name}LauncherShortcuts") {
                            template.set(layout.projectDirectory.file("src/main/shortcuts.xml"))
                            applicationId.set(variant.applicationId)
                        }
                    variant.sources.res?.addGeneratedSourceDirectory(generate, GenerateLauncherShortcutsTask::outputDir)
                }
            }
        }
}

@CacheableTask
abstract class GenerateLauncherShortcutsTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val template: RegularFileProperty

    @get:Input
    abstract val applicationId: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val shortcuts = outputDir.get().file("xml/shortcuts.xml").asFile
        shortcuts.parentFile.mkdirs()
        shortcuts.writeText(
            template
                .get()
                .asFile
                .readText()
                .replace(PLACEHOLDER, applicationId.get()),
        )
    }

    private companion object {
        const val PLACEHOLDER = "\${applicationId}"
    }
}
