plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// protocol/ and document/ are pure Kotlin and get reused by a desktop app:
// they must never import Android APIs.
val verifyNoAndroidImports = tasks.register("verifyNoAndroidImports") {
    group = "verification"
    description = "Fails if protocol/ or document/ sources import android.* or androidx.*"
    val sources = files("protocol/src", "document/src").asFileTree.matching {
        include("**/*.kt", "**/*.java")
    }
    inputs.files(sources)
    val rootPath = rootDir
    doLast {
        val pattern = Regex("""^\s*import\s+(android|androidx)\.""")
        val offenders = sources.files.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                if (pattern.containsMatchIn(line)) "${file.relativeTo(rootPath)}:${i + 1}: ${line.trim()}" else null
            }
        }
        if (offenders.isNotEmpty()) {
            throw GradleException("Android imports in pure modules:\n" + offenders.joinToString("\n"))
        }
    }
}

tasks.register("check") {
    dependsOn(verifyNoAndroidImports)
}
