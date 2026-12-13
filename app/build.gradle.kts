plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    dependenciesInfo {
        // F-Droid rejects the encrypted dependency-info blob that AGP adds by default.
        includeInApk = false
        includeInBundle = false
    }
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
    namespace = "net.waffelo.koboldpress"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }
    defaultConfig {
        applicationId = "net.waffelo.koboldpress"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }
    androidResources {
        localeFilters += listOf("en", "cs", "sk", "de", "ru")
    }
    buildFeatures {
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":render"))
    implementation(project(":bluetooth"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
}
