// proptastic-gradle-plugin: `io.proptastic`, proptastic's commands as Gradle tasks, `proptasticRun`
// first, and its settings on every test task, with no native CLI (decision 102). The commands are
// proptastic-commands', held to the contract there; the tests here run real builds through TestKit.
plugins {
    `java-gradle-plugin`
    `maven-publish`
    checkstyle
    id("net.ltgt.errorprone")
}

group = "io.proptastic"
version = rootProject.version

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

gradlePlugin {
    plugins {
        create("proptastic") {
            id = "io.proptastic"
            implementationClass = "io.proptastic.gradle.ProptasticPlugin"
            displayName = "proptastic"
            description = "Runs proptastic's commands from the build: run, fuzz, explain, example, corpus."
        }
    }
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

// The plugin and its marker into the build's own repository, beside the library's (decision 102).
publishing {
    repositories {
        maven {
            name = "build"
            url = uri(rootProject.layout.buildDirectory.dir("repo"))
        }
    }
}

// Each test runs a build of its own through TestKit, its test classes on the library's jar, as a
// reader's build would have it from Maven Central.
val library = rootProject.tasks.named<Jar>("jar")
tasks.test {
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
    systemProperty(
        "plugin.dir",
        layout.buildDirectory
            .dir("plugin-tests")
            .get()
            .asFile.path,
    )
}
