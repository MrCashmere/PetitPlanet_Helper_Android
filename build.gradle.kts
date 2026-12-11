buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // Match the Compose compiler when using AGP's built-in Kotlin.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.3.21")
    }
}

plugins {
    id("com.android.application") version "9.1.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21" apply false
}
