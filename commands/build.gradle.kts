// proptastic-commands: the CLI's commands in Java, for the Gradle and Maven plugins, so a Java
// project needs no native CLI (decision 102). It reads the files the library leaves as
// proptastic-rs's CLI reads them, and is held to the same contract: the same options, the same
// words, the same output for the same files, which its tests check against proptastic-rs's own
// fixtures, recordings of Java runs.
plugins {
    `java-library`
    id("com.vanniktech.maven.publish.base")
    checkstyle
    id("net.ltgt.errorprone")
}

group = "io.proptastic"
version = rootProject.version
description = "proptastic's commands in Java, run, fuzz, explain, example, corpus and doctor, for the Gradle and Maven plugins."

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

tasks.withType<JavaCompile>().configureEach {
    // The plugins run on the JDK the build runs on, which may be 17, the oldest proptastic takes.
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

// fuzz's worker and the agent, inside the jar, so a plugin starts the worker of its own version
// with nothing to fetch (decision 102); the agent is built for 24, so it's taken as 25's.
val worker by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
    attributes {
        attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25)
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

dependencies {
    worker(project(":proptastic-agent"))
    worker(project(":proptastic-fuzz"))
    errorprone("com.google.errorprone:error_prone_core:2.50.0")
    errorprone("com.uber.nullaway:nullaway:0.14.2")
    compileOnly("org.jspecify:jspecify:1.0.1")
    implementation(rootProject)
    testCompileOnly("org.jspecify:jspecify:1.0.1")
    testImplementation(libs.assertj)
    testImplementation(libs.jackson.databind)
    testImplementation(libs.json.schema.validator)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

checkstyle {
    toolVersion = "14.3.0"
    configFile = rootProject.file("config/checkstyle/checkstyle.xml")
    maxWarnings = 0
}

tasks.processResources {
    from(worker) {
        into("io/proptastic/commands/worker")
        rename { name -> name.replace("-${project.version}", "") }
    }
}

tasks.jar {
    archiveBaseName = "proptastic-commands"
    manifest {
        attributes("Implementation-Version" to project.version)
    }
}

// On 17, the oldest JDK a build using the plugins can run on. ContractTest reads the contract and
// the others proptastic-rs's fixtures, so a change to either runs the tests again.
// Both tiers alike (AGENTS.md's "Test tiers").
tasks.withType<Test>().matching { it.name in setOf("test", "integrationTest") }.configureEach {
    useJUnitPlatform()
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }
    inputs.file(rootProject.file("contract/v1.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("contract", rootProject.file("contract/v1.json").path)
    inputs.dir("src/test/fixtures").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("fixtures", file("src/test/fixtures").path)
    // TLC as the library's build fetches it, which TlcTest runs
    val tlc = rootProject.tasks.named("fetchTlaTools")
    dependsOn(tlc)
    systemProperty("tlc.jar", tlc.map { it.outputs.files.singleFile.path }.get())
}

// Published as io.proptastic:proptastic-commands, and into the build's own repository for the
// Maven plugin's tests (decision 102); the root build has the rest.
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
