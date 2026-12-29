buildscript {
    dependencies {
        // AGP 9 has built-in Kotlin support. Pin the compiler it uses to the catalogue version so
        // Android and JVM modules are compiled by the same Kotlin release.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
