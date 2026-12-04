// proptastic-commands: the CLI's five commands in Java, for the Gradle and Maven plugins, so a Java
// project needs no native CLI (decision 102). It reads the files the library leaves as
// proptastic-rs's CLI reads them, and is held to the same contract: the same options, the same
// words, the same output for the same files, which its tests check against proptastic-rs's own
// fixtures, recordings of Java runs.
plugins {
    `java-library`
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

dependencies {
    errorprone("com.google.errorprone:error_prone_core:2.50.0")
    errorprone("com.uber.nullaway:nullaway:0.14.2")
    compileOnly("org.jspecify:jspecify:1.0.1")
    implementation(rootProject)
    testCompileOnly("org.jspecify:jspecify:1.0.1")
    testImplementation(libs.assertj)
    testImplementation(libs.jackson.databind)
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
    archiveBaseName = "proptastic-commands"
    manifest {
        attributes("Implementation-Version" to project.version)
    }
}

// On 17, the oldest JDK a build using the plugins can run on. ContractTest reads the contract and
// the others proptastic-rs's fixtures, so a change to either runs the tests again.
tasks.test {
    useJUnitPlatform()
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }
    inputs.file(rootProject.file("contract/v1.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("contract", rootProject.file("contract/v1.json").path)
    inputs.dir("src/test/fixtures").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("fixtures", file("src/test/fixtures").path)
}
