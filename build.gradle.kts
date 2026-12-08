buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // GeckoView ships a newer Kotlin stdlib than AGP's built-in Kotlin, so upgrade it
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.1.1" apply false
}
