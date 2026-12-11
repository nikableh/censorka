import com.android.build.api.dsl.Lint
import org.gradle.api.Project

internal fun Project.configureLint(lint: Lint) =
    with(lint) {
        warningsAsErrors = true
        abortOnError = true
        baseline = file("lint-baseline.xml")
        // Versions follow docs/architecture.md, and these checks also make lint results depend on the network
        disable += setOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable")
    }
