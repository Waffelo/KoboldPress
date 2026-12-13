plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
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
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.serialization.json)
    // @Preview support. Lanes may not edit the version catalog, so these are plain coordinates for
    // now; the version comes from the pinned Compose BOM. TODO(M1 integration): move to the catalog.
    //noinspection UseTomlInstead
    implementation("androidx.compose.ui:ui-tooling-preview")
    //noinspection UseTomlInstead
    debugImplementation("androidx.compose.ui:ui-tooling")
}
