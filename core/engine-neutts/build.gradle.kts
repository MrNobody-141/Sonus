plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}
android {
    namespace = "com.sonus.core.engine.neutts"
    compileSdk = 36
    // NDK r28+: required for 16 KB page-size alignment on Android 15/16 devices.
    ndkVersion = "28.0.13004108"
    defaultConfig { minSdk = 31
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { ndkBuild { abiFilters += "arm64-v8a" } } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
    externalNativeBuild { ndkBuild { path = file("src/main/cpp/Android.mk") } }
    packaging { jniLibs { useLegacyPackaging = false } }
}
dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:model"))
    implementation(project(":core:engine-api"))
    implementation(project(":core:text"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.junit)
}
