plugins {
    id("com.android.application")
}

// Passed in by the GitHub Actions workflow (-PgeckoVersion=...)
val geckoVersion: String = providers.gradleProperty("geckoVersion").orNull
    ?: error("Set -PgeckoVersion=<GeckoView version>. See https://maven.mozilla.org/?prefix=maven2/org/mozilla/geckoview/")

android {
    namespace = "com.pocketfox.browser"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.pocketfox.browser"
        minSdk = 26
        targetSdk = 35
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = "0.1.0"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        val ksPath = System.getenv("KEYSTORE_PATH")
        if (ksPath != null) {
            create("pocketfox") {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (System.getenv("KEYSTORE_PATH") != null) {
                signingConfig = signingConfigs.getByName("pocketfox")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:$geckoVersion")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}
