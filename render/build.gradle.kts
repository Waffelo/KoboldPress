plugins {
    alias(libs.plugins.android.library)
}

android {
    lint {
        warningsAsErrors = true
        abortOnError = true
        // Version bumps are deliberate (pinned for reproducible builds): keep these visible but non-fatal.
        informational +=
            setOf(
                "GradleDependency",
                "AndroidGradlePluginVersion",
                "OldTargetApi",
                "NewerVersionAvailable",
            )
    }
    namespace = "net.waffelo.koboldpress.render"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }
    defaultConfig {
        minSdk = 31
    }
    testOptions {
        unitTests.all { it.useJUnitPlatform() }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":document"))
    implementation(libs.androidx.core.ktx)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.platform.launcher)
}
