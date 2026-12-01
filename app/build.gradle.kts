import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "local.dynamicalarm"
    compileSdk = 35

    defaultConfig {
        applicationId = "local.dynamicalarm"
        minSdk = 31
        targetSdk = 35
        versionCode = 10
        versionName = "0.1.9"
    }

    buildFeatures.viewBinding = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

dependencies {
    implementation(project(":core"))
    testImplementation("junit:junit:4.13.2")
    // Run the persistence tests with a JVM implementation of Android's JSON API.
    testImplementation("org.json:json:20240303")
}
