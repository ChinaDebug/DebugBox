import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.tvbox.kotlin.core.design"
    compileSdk = 37

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    api(project(":core:common"))

    api(libs.androidx.compose.runtime)
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.ui.graphics)
    api(libs.androidx.compose.ui.tooling.preview)
    api(libs.androidx.compose.foundation)
    api(libs.androidx.compose.animation)
    api(libs.androidx.material3)
    api(libs.androidx.activity.compose)
    api(libs.androidx.lifecycle.runtime.compose)

    api(libs.coil)
    api(libs.coil.compose)
    api(libs.coil.network.okhttp)
    api(libs.coil.svg)
    // Material 动态取色，用于 Hero 下方背景
    implementation(libs.materialkolor)

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    debugApi(libs.androidx.compose.ui.tooling)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}
