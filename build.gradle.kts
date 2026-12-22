buildscript {
    dependencies {
        // AGP 9 embarque son propre Kotlin : on impose la même version que le plugin Compose.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
