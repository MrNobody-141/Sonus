// Root build — plugin versions only. All library versions live in gradle/libs.versions.toml
// so upgrading a dependency is a one-line change (see ARCHITECTURE.md §8).
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
