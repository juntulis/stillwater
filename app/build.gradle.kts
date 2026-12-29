import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.zenmobile.browser"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Su šiuo vardu programa platinama. Vėliau keisti negalima: Android tai laikytų kita programa.
        applicationId = "app.stillwater.browser"
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "0.1.2"
        ndk { abiFilters += "arm64-v8a" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures.compose = true

    // Sąsaja lietuviška ir angliška. Kalbą galima pasirinkti ir programos nustatymuose Android'e.
    androidResources {
        localeFilters += listOf("en", "lt")
        generateLocaleConfig = true
    }

    // Testuose tikrinami lietuviški tekstai.
    testOptions.unitTests.all { it.systemProperty("user.language", "lt") }

    // Licencijos ir privatumo aprašas rodomi ir pačioje programoje.
    sourceSets["main"].assets.srcDir(rootProject.file("legal"))

    // Gecko bibliotekos APK viduje suspaustos: failas siunčiamas į telefoną per internetą.
    packaging.jniLibs.useLegacyPackaging = true
}

// Kūrimo versija palieka senąjį vardą, kad telefone liktų jos skirtukai ir paskyra.
androidComponents {
    onVariants(selector().withBuildType("debug")) { it.applicationId = "dev.zenmobile.browser" }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

dependencies {
    implementation(project(":sync"))
    implementation(libs.geckoview)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    // Mozilla paskyra. Telemetrijos (Glean) ir antro HTTP kliento nereikia: be jų viskas veikia.
    implementation(libs.mozilla.fxaclient) { exclude(group = "org.mozilla.telemetry") }
    implementation(libs.mozilla.viaduct) { exclude(module = "concept-fetch") }
    implementation(libs.mozilla.init) { exclude(module = "errorsupport") }
    testImplementation(libs.json)
    testImplementation(libs.junit)
}
