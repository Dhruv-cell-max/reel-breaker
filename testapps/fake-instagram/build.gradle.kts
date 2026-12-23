// TEST ONLY. A stand-in with Instagram's package name and view names, so emulator tests can drive
// the real accessibility service. Never install it on a real phone and never distribute it.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.instagram.android"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.instagram.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "test-fixture"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
