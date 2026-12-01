plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

group = "com.ahmed.mangatower"
version = "0.1.0"

kotlin {
    jvmToolchain(21)
}

dependencies {
    // OkHttp 5.4.0: the version extension packages target; the host ships
    // exactly it so parent-classloader delegation serves them this copy.
    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    implementation("org.jsoup:jsoup:1.18.3")
    // jsoup's API carries @Nullable annotations whose class must be on the
    // classpath, or Kotlin 2.4 fails inferred types with
    // MISSING_DEPENDENCY_IN_INFERRED_TYPE_ANNOTATION_ERROR.
    implementation("org.jspecify:jspecify:1.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    testLogging { events("passed", "failed", "skipped") }
    // Live-proof tests are opt-in: -Dlive=true
    systemProperty("live", System.getProperty("live") ?: "false")
}
