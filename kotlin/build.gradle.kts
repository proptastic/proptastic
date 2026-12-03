// proptastic-kotlin: Kotlin's own ways into proptastic, in a jar of their own, so the library's
// jar needs no Kotlin. Today, .with(Line::quantity, …) naming a data class's property by Kotlin's
// KProperty1 (decision 44). It depends on the library and on Kotlin's standard library, which any
// Kotlin project has.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

group = "io.proptastic"
version = rootProject.version

repositories {
    mavenCentral()
}

dependencies {
    api(rootProject)
    api(libs.kotlin.stdlib)
    testImplementation(libs.assertj)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

kotlin {
    jvmToolchain(17)
    explicitApi()
    compilerOptions.allWarningsAsErrors = true
}

tasks.test {
    useJUnitPlatform()
    systemProperty(
        "proptastic.dir",
        layout.buildDirectory
            .dir("proptastic-test")
            .get()
            .asFile.path,
    )
}
