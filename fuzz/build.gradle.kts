// proptastic-fuzz: fuzz's worker (decision 70). The CLI starts it on the project's own test class
// path, with the agent adding coverage, and drives it over protocol 1: tab-separated commands on
// stdin, answers on stdout, the tests' own output on stderr. It runs a property's test through the
// JUnit Platform Launcher, with a search armed for it (decision 69). It needs nothing of its own
// at run time: the library and the Launcher are on the class path it's given.
plugins {
    `java-library`
    id("com.vanniktech.maven.publish.base")
    checkstyle
    id("net.ltgt.errorprone")
}

group = "io.proptastic"
version = rootProject.version
description = "fuzz's worker: searches a project's properties for the proptastic fuzz command, on its own test class path."

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

tasks.withType<JavaCompile>().configureEach {
    // it starts on any JDK the library runs on, to say NOT-READY on one the agent can't
    options.release = 17
    options.compilerArgs.addAll(listOf("-Werror", "-Xlint:all"))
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
    compileOnly(rootProject)
    compileOnly(platform(libs.junit.bom))
    compileOnly(libs.junit.platform.launcher)
    testCompileOnly("org.jspecify:jspecify:1.0.1")
    testImplementation(rootProject)
    testImplementation(libs.assertj)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.junit.platform.launcher)
}

checkstyle {
    toolVersion = "14.3.0"
    configFile = rootProject.file("config/checkstyle/checkstyle.xml")
}

tasks.jar {
    archiveBaseName = "proptastic-fuzz"
    manifest {
        attributes(
            "Main-Class" to "io.proptastic.fuzz.Worker",
            "Implementation-Version" to project.version,
        )
    }
}

// The protocol's test kit: a scripted CLI starts the worker as the CLI would, on this module's
// test class path with the agent adding coverage to io.proptastic.targets, whose properties are
// what it searches. They fail on purpose, so this task never runs them itself.
val agentJar = project(":proptastic-agent").tasks.named<Jar>("jar")
// Both tiers alike (AGENTS.md's "Test tiers").
tasks.withType<Test>().matching { it.name in setOf("test", "integrationTest") }.configureEach {
    useJUnitPlatform { excludeTags("target") }
    dependsOn(agentJar, tasks.jar)
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    systemProperty(
        "worker.agent",
        agentJar
            .get()
            .archiveFile
            .get()
            .asFile.path,
    )
    systemProperty(
        "worker.jar",
        tasks.jar
            .get()
            .archiveFile
            .get()
            .asFile.path,
    )
    systemProperty(
        "worker.java",
        javaToolchains
            .launcherFor { languageVersion = JavaLanguageVersion.of(25) }
            .get()
            .executablePath.asFile.path,
    )
    systemProperty(
        "worker.dir",
        layout.buildDirectory
            .dir("proptastic-worker")
            .get()
            .asFile.path,
    )
}

// Published as io.proptastic:proptastic-fuzz (the root build has the rest).
mavenPublishing {
    configure(
        com.vanniktech.maven.publish.JavaLibrary(
            com.vanniktech.maven.publish.JavadocJar
                .Javadoc(),
            com.vanniktech.maven.publish.SourcesJar
                .Sources(),
        ),
    )
}
