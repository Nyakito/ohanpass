plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Plain Kotlin: the vault, its encryption and the generator, with no Android, so it runs and is tested on any computer.
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    // Argon2id, the step that turns the master password into a key.
    implementation("org.bouncycastle:bcprov-jdk18on:1.86")
    testImplementation(kotlin("test"))
}

java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
tasks.test {
    useJUnitPlatform()
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
