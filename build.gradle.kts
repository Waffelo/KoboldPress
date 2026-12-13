plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.detekt)
}

// protocol/ and document/ are pure Kotlin and get reused by a desktop app:
// they must never import Android APIs.
val verifyNoAndroidImports =
    tasks.register("verifyNoAndroidImports") {
        group = "verification"
        description = "Fails if protocol/ or document/ sources import android.* or androidx.*"
        val sources =
            files("protocol/src", "document/src").asFileTree.matching {
                include("**/*.kt", "**/*.java")
            }
        inputs.files(sources)
        val rootPath = rootDir
        doLast {
            val pattern = Regex("""^\s*import\s+(android|androidx)\.""")
            val offenders =
                sources.files.flatMap { file ->
                    file.readLines().mapIndexedNotNull { i, line ->
                        val isAndroidImport = pattern.containsMatchIn(line)
                        if (isAndroidImport) {
                            "${file.relativeTo(rootPath)}:${i + 1}: ${line.trim()}"
                        } else {
                            null
                        }
                    }
                }
            if (offenders.isNotEmpty()) {
                throw GradleException("Android imports in pure modules:\n" + offenders.joinToString("\n"))
            }
        }
    }

// ktlint: the Gradle plugin is only published on the Gradle Plugin Portal, so run the pinned CLI from Maven Central.
val ktlint = configurations.create("ktlint")
dependencies {
    ktlint(variantOf(libs.ktlint.cli) { classifier("all") })
}

fun registerKtlint(
    name: String,
    description: String,
    vararg extraArgs: String,
) = tasks.register<JavaExec>(name) {
    group = "verification"
    this.description = description
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    args(*extraArgs, "**/src/**/*.kt", "**/*.kts", "!**/build/**", "!.claude/**", "!.kotlin/**")
    workingDir = rootDir
}

val ktlintCheck = registerKtlint("ktlintCheck", "Checks Kotlin code style with ktlint")
registerKtlint("ktlintFormat", "Formats Kotlin code with ktlint", "--format")

detekt {
    source.setFrom(
        fileTree(rootDir) {
            include("*/src/**/*.kt", "*.kts", "*/*.kts")
            exclude("**/build/**", ".claude/**")
        },
    )
    config.setFrom("config/detekt/detekt.yml")
    buildUponDefaultConfig = true
}

// No module may pull in proprietary Google/Firebase/ML Kit/Crashlytics libraries (F-Droid, GrapheneOS).
// Each module checks its own resolved runtime classpaths; the root task just aggregates them.
abstract class CheckNoProprietaryDeps : DefaultTask() {
    @get:Input
    abstract val resolvedRoots: ListProperty<ResolvedComponentResult>

    @get:Input
    abstract val forbiddenGroups: ListProperty<String>

    @get:Input
    abstract val modulePath: Property<String>

    @TaskAction
    fun check() {
        val offenders =
            resolvedRoots
                .get()
                .flatMap { root ->
                    val visited = mutableSetOf<ResolvedComponentResult>()
                    val queue = ArrayDeque(listOf(root))
                    while (queue.isNotEmpty()) {
                        val next = queue.removeFirst()
                        if (visited.add(next)) {
                            queue += next.dependencies.filterIsInstance<ResolvedDependencyResult>().map { it.selected }
                        }
                    }
                    visited.mapNotNull { it.moduleVersion }
                }.filter { id -> forbiddenGroups.get().any { id.group.startsWith(it) } }
                .map { "${it.group}:${it.name}:${it.version}" }
                .distinct()
        if (offenders.isNotEmpty()) {
            throw GradleException(
                "Proprietary dependencies in ${modulePath.get()}:\n" + offenders.joinToString("\n"),
            )
        }
    }
}

// Entries are group prefixes (matched with startsWith).
val proprietaryGroups =
    listOf(
        "com.google.android.gms",
        "com.google.android.play",
        "com.google.android.datatransport",
        "com.google.android.libraries",
        "com.google.firebase",
        "com.google.mlkit",
        "com.crashlytics",
    )
subprojects {
    val perModule =
        tasks.register<CheckNoProprietaryDeps>("checkNoProprietaryDeps") {
            group = "verification"
            description = "Fails if a runtime classpath contains a proprietary dependency group"
            forbiddenGroups.set(proprietaryGroups)
            modulePath.set(path)
        }
    afterEvaluate {
        configurations
            .matching { it.isCanBeResolved && it.name.endsWith("runtimeClasspath", ignoreCase = true) }
            .all { perModule.configure { resolvedRoots.add(incoming.resolutionResult.rootComponent) } }
    }
}

val checkNoProprietaryDeps =
    tasks.register("checkNoProprietaryDeps") {
        group = "verification"
        description = "Fails if any module's runtime classpath contains a proprietary dependency group"
        dependsOn(subprojects.map { "${it.path}:checkNoProprietaryDeps" })
    }

tasks.register("check") {
    dependsOn(verifyNoAndroidImports, checkNoProprietaryDeps, ktlintCheck, tasks.named("detekt"))
}
