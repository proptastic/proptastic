// proptastic-internet: the internet module (decision 94). IP addresses, host names, emails and
// URLs, each drawn by construction in a profile it names, so a shrunk value is still one. Its
// words are provisional: a profile may change in a minor release. It needs only the library, and
// builds its domains from the library's public words, as any module of a user's own could.
plugins {
    `java-library`
    id("com.vanniktech.maven.publish.base")
    checkstyle
    id("net.ltgt.errorprone")
}

group = "io.proptastic"
version = rootProject.version
description = "IP addresses, host names, emails and URLs for proptastic, each drawn in a profile it names."

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 17
    options.compilerArgs.addAll(listOf("-Werror", "-Xlint:all"))
    if (name == "compileJava") {
        options.compilerArgs.add("-Xlint:-exports") // as the library's: JSpecify is in no POM
    }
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
    api(rootProject)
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
}

tasks.jar {
    archiveBaseName = "proptastic-internet"
    manifest {
        attributes("Implementation-Version" to project.version)
    }
}

// On 17, the oldest JDK a project using proptastic can have, as the library's tests run.
tasks.test {
    useJUnitPlatform()
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }
    systemProperty("contract", rootProject.file("contract/v1.json").path)
}

// Folders of its own for each test (the root build's OwnFolders).
sourceSets.test {
    java.srcDir(rootProject.file("src/isolation/java"))
    resources.srcDir(rootProject.file("src/isolation/resources"))
}

// Published as io.proptastic:proptastic-internet (the root build has the rest).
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
