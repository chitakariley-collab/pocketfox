plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Passed in by the GitHub Actions workflow (-PgeckoVersion=...)
val geckoVersion: String = providers.gradleProperty("geckoVersion").orNull
    ?: error("Set -PgeckoVersion=<GeckoView version>. See https://maven.mozilla.org/?prefix=maven2/org/mozilla/geckoview/")

android {
    namespace = "com.pocketfox.browser"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.pocketfox.browser"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:$geckoVersion")
}
