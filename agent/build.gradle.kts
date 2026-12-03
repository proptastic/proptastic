// proptastic-agent: switch points for .threads(n) in code that isn't written for them (decision
// 63). A Java agent, -javaagent:proptastic-agent.jar=com/example/, that rewrites the named
// packages' classes as they load: their fields, monitors, locks and concurrent calls call
// io.proptastic.Points. The rewriting sits behind the Rewriter service, picked by the running
// JDK; the first is the JDK's own ClassFile API, final from 24, so the test JVM needs 24 or later.
// The library is what the rewritten code calls, on the test's own class path: the agent needs
// nothing else.
plugins {
    java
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
    options.release = 24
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
}

tasks.jar {
    archiveBaseName = "proptastic-agent"
    manifest {
        attributes("Premain-Class" to "io.proptastic.agent.Agent")
    }
}

// The test kit: the races in io.proptastic.races, run on JDK 25 with the agent rewriting that
// package. Any rewriter must pass it (agent/README.md).
tasks.test {
    useJUnitPlatform()
    dependsOn(tasks.jar)
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    val agentJar =
        tasks.jar
            .get()
            .archiveFile
            .get()
            .asFile.path
    jvmArgs("-javaagent:$agentJar=io/proptastic/races/,io/proptastic/branches/;points,coverage")
    systemProperty(
        "proptastic.dir",
        layout.buildDirectory
            .dir("proptastic-test")
            .get()
            .asFile.path,
    )
    systemProperty("proptastic.replay", "false")
    systemProperty("proptastic.corpus", "off")
    systemProperty("captures.dir", file("captures").path)
    systemProperty("captures.write", providers.gradleProperty("captures.write").getOrElse("false"))
    inputs.dir("captures").withPathSensitivity(PathSensitivity.RELATIVE)
}
