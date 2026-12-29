import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

dependencies {
    // Android turi savo org.json, todėl į programą ši biblioteka nepatenka.
    compileOnly(libs.json)
    testImplementation(libs.json)
    testImplementation(libs.coroutines.core)
    testImplementation(libs.junit)
}
