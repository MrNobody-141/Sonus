plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}
android {
    namespace = "com.sonus.core.engine.neutts"
    compileSdk = 36
    defaultConfig { minSdk = 31
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { ndkBuild { abiFilters += "arm64-v8a" } } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    externalNativeBuild { ndkBuild { path = file("src/main/cpp/Android.mk") } }
    packaging { jniLibs { useLegacyPackaging = false } }
}
dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:model"))
    implementation(project(":core:engine-api"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.junit)
}
