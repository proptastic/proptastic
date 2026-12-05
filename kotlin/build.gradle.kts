// proptastic-kotlin: Kotlin's own ways into proptastic, in a jar of their own, so the library's
// jar needs no Kotlin. Today, .with(Line::quantity, …) naming a data class's property by Kotlin's
// KProperty1 (decision 44). It depends on the library and on Kotlin's standard library, which any
// Kotlin project has.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("com.vanniktech.maven.publish.base")
}

group = "io.proptastic"
version = rootProject.version
description = "Kotlin's ways into proptastic, such as .with(Line::quantity, …) by a data class's property."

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

// Folders of its own for each test (the root build's OwnFolders).
sourceSets.test {
    java.srcDir(rootProject.file("src/isolation/java"))
    resources.srcDir(rootProject.file("src/isolation/resources"))
}

tasks.test {
    useJUnitPlatform()
}

// Published as io.proptastic:proptastic-kotlin (the root build has the rest). Its javadoc jar is
// empty: Central requires one, and its API's docs are the site's Kotlin pages.
mavenPublishing {
    configure(
        com.vanniktech.maven.publish.KotlinJvm(
            com.vanniktech.maven.publish.JavadocJar
                .Empty(),
            com.vanniktech.maven.publish.SourcesJar
                .Sources(),
        ),
    )
}
