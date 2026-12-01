plugins {
    id("com.android.library")
}

android {
    namespace = "eu.kanade.tachiyomi.hostlib"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    // Extensions-lib 1.6 API surface (eu.kanade.tachiyomi.*) is implemented by
    // this module. Extensions target OkHttp 5.4.0 — the host ships exactly it
    // so parent-classloader delegation gives extension code this copy.
    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    // Companion transports some extensions link against at runtime.
    implementation("com.squareup.okhttp3:okhttp-brotli:5.4.0")
    implementation("com.squareup.okhttp3:okhttp-zstd:5.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json-okio:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    // ConfigurableSource.setupPreferenceScreen references PreferenceScreen.
    implementation("androidx.preference:preference:1.2.1")
    // Injekt 1.16.1 — the exact registry API the extension packages link
    // against (verified from their dex: InjektKt.getInjekt,
    // InjektFactory.getInstance, api.FullTypeReference).
    implementation("uy.kohesive.injekt:injekt-api:1.16.1")
    implementation("uy.kohesive.injekt:injekt-core:1.16.1")
}
