plugins {
    alias(libs.plugins.android.library)
}

android {
    lint {
        warningsAsErrors = true
        abortOnError = true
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
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":protocol"))
}
