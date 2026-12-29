buildscript {
    // AGP 9 má Kotlin vestavěný; tímto se jeho verze sjednotí s Compose compilerem.
    dependencies { classpath(libs.kotlin.gradle) }
}
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
