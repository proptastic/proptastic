// proptastic-gradle-plugin: `io.proptastic`, proptastic's commands as Gradle tasks, `proptasticRun`
// first, and its settings on every test task, with no native CLI (decision 102). The commands are
// proptastic-commands', held to the contract there; the tests here run real builds through TestKit.
plugins {
    `java-library`
    `java-gradle-plugin`
    id("com.vanniktech.maven.publish.base")
    id("com.gradle.plugin-publish")
    checkstyle
    id("net.ltgt.errorprone")
}

group = "io.proptastic"
version = rootProject.version
// What the Gradle Plugin Portal shows as its listing, and Maven Central as the POM's description.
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
    // a build may run on 17, the oldest JDK proptastic takes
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

// Published to Maven Central with the other modules, and to the Gradle Plugin Portal, as
// mutastic's plugin is.
gradlePlugin {
    // TestKit's builds find the plugin under test from the integration tier, where they run.
    testSourceSets(sourceSets["integrationTest"])
    website = "https://docs.proptastic.io"
    vcsUrl = "https://github.com/proptastic/proptastic"
    plugins {
        create("proptastic") {
            id = "io.proptastic"
            implementationClass = "io.proptastic.gradle.ProptasticPlugin"
            displayName = "proptastic"
            description = project.description
            tags = listOf("property-based-testing", "testing", "fuzzing", "java", "kotlin")
        }
    }
}
mavenPublishing {
    configure(
        com.vanniktech.maven.publish
            .GradlePublishPlugin(),
    )
}

dependencies {
    errorprone("com.google.errorprone:error_prone_core:2.50.0")
    errorprone("com.uber.nullaway:nullaway:0.14.2")
    compileOnly("org.jspecify:jspecify:1.0.1")
    implementation(project(":proptastic-commands"))
    testCompileOnly("org.jspecify:jspecify:1.0.1")
    testImplementation(rootProject)
    testImplementation(libs.assertj)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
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

// Each test runs a build of its own through TestKit, its test classes on the library's jar, as a
// reader's build would have it from Maven Central.
val library = rootProject.tasks.named<Jar>("jar")
// Both tiers alike (AGENTS.md's "Test tiers").
tasks.withType<Test>().matching { it.name in setOf("test", "integrationTest") }.configureEach {
    useJUnitPlatform()
    dependsOn(library)
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }
    maxParallelForks = 1
    systemProperty(
        "library.jar",
        library
            .get()
            .archiveFile
            .get()
            .asFile.path,
    )
    systemProperty(
        "junit.version",
        libs.versions.junit
            .get(),
    )
    // a test build's test task on 25, so fuzz's worker can run there with the agent
    systemProperty(
        "jdk25.home",
        javaToolchains
            .launcherFor { languageVersion = JavaLanguageVersion.of(25) }
            .get()
            .metadata.installationPath.asFile.path,
    )
    // TestKit's Gradle home, kept between builds and runs, so a test build's dependencies come
    // from Maven Central once, not once a run: CI caches it, where Maven Central's 429s failed one
    // run in five. It holds only what Gradle caches; what proptastic writes stays in each test's
    // build, under plugin.dir.
    systemProperty(
        "testkit.dir",
        gradle.gradleUserHomeDir
            .resolve("proptastic-testkit")
            .path,
    )
    systemProperty(
        "plugin.dir",
        layout.buildDirectory
            .dir("plugin-tests")
            .get()
            .asFile.path,
    )
}
