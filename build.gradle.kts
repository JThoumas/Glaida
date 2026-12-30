// The Android Gradle Plugin asks for old versions of these, with known vulnerabilities.
buildscript {
    dependencies {
        constraints {
            libs.bundles.build.tool.fixes.get().forEach { classpath(it) { because("the versions the plugins ask for have known vulnerabilities") } }
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}
