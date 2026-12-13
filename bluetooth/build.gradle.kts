plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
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
    namespace = "net.waffelo.koboldpress.bluetooth"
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
    implementation(project(":protocol"))
    implementation(libs.androidx.core.ktx) // brings androidx.annotation (@RequiresPermission)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(libs.kotlinx.coroutines.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}
