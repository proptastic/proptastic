// proptastic-maven-plugin: `io.proptastic:proptastic-maven-plugin`, goal prefix `proptastic`,
// proptastic's commands as goals, `proptastic:run` first, and, as a lifecycle extension
// (`<extensions>true</extensions>`), its settings on Surefire and Failsafe, with no native CLI
// (decision 102). The commands are proptastic-commands', held to the contract there; the tests here
// run real builds of sample-maven through its Maven wrapper.
plugins {
    `java-library`
    id("com.vanniktech.maven.publish.base")
    checkstyle
    id("net.ltgt.errorprone")
    id("org.gradlex.maven-plugin-development")
}

group = "io.proptastic"
version = rootProject.version
description = "Runs proptastic's commands from the build: run, fuzz, explain, example, corpus, doctor."

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

tasks.withType<JavaCompile>().configureEach {
    // Maven may run on 17, the oldest JDK proptastic takes
    options.release = 17
    options.compilerArgs.addAll(listOf("-Werror", "-Xlint:all", "-Xlint:-processing"))
    (options as ExtensionAware).extensions.configure<net.ltgt.gradle.errorprone.ErrorProneOptions> {
        error("Varifier", "IdentifierName", "MissingDefault", "RedundantOverride")
        if (name.contains("Test")) {
            disable("NullAway")
        } else {
            error("NullAway")
            option("NullAway:OnlyNullMarked", "true")
            option("NullAway:JSpecifyMode", "true")
        }
    }
}

dependencies {
    errorprone("com.google.errorprone:error_prone_core:2.50.0")
    errorprone("com.uber.nullaway:nullaway:0.14.2")
    compileOnly("org.jspecify:jspecify:1.0.1")
    implementation(project(":proptastic-commands"))
    // Setting, the settings the plugin's configuration names
    implementation(rootProject)
    compileOnly(libs.maven.core)
    compileOnly(libs.maven.plugin.api)
    compileOnly(libs.maven.plugin.annotations)
    testCompileOnly("org.jspecify:jspecify:1.0.1")
    testImplementation(libs.assertj)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

mavenPlugin {
    goalPrefix = "proptastic"
}

checkstyle {
    toolVersion = "14.3.0"
    configFile = rootProject.file("config/checkstyle/checkstyle.xml")
    maxWarnings = 0
}

tasks.jar {
    manifest {
        attributes("Implementation-Version" to project.version)
    }
}

// Published as io.proptastic:proptastic-maven-plugin, and into the build's own repository for its
// tests; the root build has the rest.
mavenPublishing {
    configure(
        com.vanniktech.maven.publish.JavaLibrary(
            com.vanniktech.maven.publish.JavadocJar
                .Javadoc(),
            com.vanniktech.maven.publish.SourcesJar
                .Sources(),
        ),
    )
    pom {
        packaging = "maven-plugin"
    }
}

// Each test builds a copy of sample-maven with the plugin, through the sample's own Maven wrapper,
// against the build's repository: Maven and what it fetches go in a directory inside the build,
// never ~/.m2.
// Both tiers alike (AGENTS.md's "Test tiers").
tasks.withType<Test>().matching { it.name in setOf("test", "integrationTest") }.configureEach {
    useJUnitPlatform()
    dependsOn(
        rootProject.tasks.named("publishAllPublicationsToBuildRepository"),
        project(":proptastic-commands").tasks.named("publishAllPublicationsToBuildRepository"),
        tasks.named("publishAllPublicationsToBuildRepository"),
    )
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    maxParallelForks = 1
    inputs.dir(rootProject.file("sample-maven")).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("sample", rootProject.file("sample-maven").path)
    systemProperty("repo", rootProject.layout.buildDirectory.dir("repo").get().asFile.path)
    systemProperty("version", project.version.toString())
    systemProperty("maven.dir", layout.buildDirectory.dir("maven-tests").get().asFile.path)
    systemProperty(
        "jdk17.home",
        javaToolchains
            .launcherFor { languageVersion = JavaLanguageVersion.of(17) }
            .get()
            .metadata.installationPath.asFile.path,
    )
    systemProperty(
        "jdk25.home",
        javaToolchains
            .launcherFor { languageVersion = JavaLanguageVersion.of(25) }
            .get()
            .metadata.installationPath.asFile.path,
    )
}
