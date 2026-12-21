// proptastic-agent: switch points for .threads(n) in code that isn't written for them (decision
// 63). A Java agent, -javaagent:proptastic-agent.jar=com/example/, that rewrites the named
// packages' classes as they load: their fields, monitors, locks and concurrent calls call
// io.proptastic.Points. The rewriting sits behind the Rewriter service, picked by the running
// JDK; the first is the JDK's own ClassFile API, final from 24, so the test JVM needs 24 or later.
// The library is what the rewritten code calls, on the test's own class path: the agent needs
// nothing else. The premain is built for 17, the oldest JDK a project can have, so below 24 the
// JVM starts and is told nothing is rewritten; the rewriter, in src/classfile, for 24.
plugins {
    `java-library`
    id("com.vanniktech.maven.publish.base")
    checkstyle
    id("net.ltgt.errorprone")
}

group = "io.proptastic"
version = rootProject.version
description = "The optional Java agent: switch points for .threads(n) in code that isn't written for them."

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

// The JDK 24 rewriter, apart from the premain so the premain loads on any JDK.
val classfile: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
}
configurations[classfile.compileOnlyConfigurationName].extendsFrom(configurations.compileOnly.get())

tasks.withType<JavaCompile>().configureEach {
    options.release = if (name == "compileJava") 17 else 24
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
    testImplementation(classfile.output)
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
    from(classfile.output)
    manifest {
        attributes("Premain-Class" to "io.proptastic.agent.Agent")
    }
}

// Folders of its own for each test (the root build's OwnFolders).
sourceSets.test {
    java.srcDir(rootProject.file("src/isolation/java"))
    resources.srcDir(rootProject.file("src/isolation/resources"))
}

// The test kit: the races in io.proptastic.races, run on JDK 25 with the agent rewriting that
// package. Any rewriter must pass it (agent/README.md).
// Both tiers alike (AGENTS.md's "Test tiers").
tasks.withType<Test>().matching { it.name in setOf("test", "integrationTest") }.configureEach {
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
    // LoadingTest's JVMs, one per order of loading, run the agent on io.proptastic.board alone
    systemProperty("agent.jar", agentJar)
    // OlderJdkTest's JVM, the oldest JDK a project using proptastic can have
    val jdk17 = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }
    systemProperty(
        "jdk17.java",
        jdk17
            .get()
            .executablePath.asFile.path,
    )
    systemProperty("proptastic.replay", "false")
    systemProperty("proptastic.corpus", "off")
    systemProperty("captures.dir", file("captures").path)
    systemProperty("captures.write", providers.gradleProperty("captures.write").getOrElse("false"))
    inputs.dir("captures").withPathSensitivity(PathSensitivity.RELATIVE)
    // the fuzzing page's searches run in a JVM of their own, below, and its reader's properties
    // fail on purpose, so only those searches run them
    filter {
        excludeTestsMatching("fuzzing.*")
        excludeTestsMatching("codec.*")
    }
}

// The fuzzing page's searches (docs/src/content/docs/concepts/fuzzing.mdx): codec's header reader,
// searched at random and by the library's coverage-guided search, on JDK 25 with the agent
// counting codec's branches alone, as proptastic fuzz's worker searches it. A JVM of its own, so
// the branches loaded are codec's. Every count the page shows is what these searches did, in
// docs/src/data/fuzzing.json: -Pdocs.write=true (`just docs-output`) writes it again.
val fuzzingSearches by tasks.registering(Test::class) {
    description = "Runs the fuzzing page's searches, and checks the page's data is what they do."
    group = "verification"
    testClassesDirs =
        sourceSets.test
            .get()
            .output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform()
    filter { includeTestsMatching("fuzzing.*") }
    dependsOn(tasks.jar)
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    val agentJar =
        tasks.jar
            .get()
            .archiveFile
            .get()
            .asFile.path
    jvmArgs("-javaagent:$agentJar=codec/;points,coverage")
    systemProperty("proptastic.replay", "false")
    systemProperty("proptastic.corpus", "off")
    val data = rootProject.file("docs/src/data")
    systemProperty("docs.data", data.path)
    systemProperty("docs.write", providers.gradleProperty("docs.write").getOrElse("false"))
    inputs.file(data.resolve("fuzzing.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    // the page, whose prose gives some of the counts
    val page = rootProject.file("docs/src/content/docs/concepts/fuzzing.mdx")
    systemProperty("docs.dir", rootProject.file("docs/src/content/docs").path)
    inputs.file(page).withPathSensitivity(PathSensitivity.RELATIVE)
    // and proptastic fuzz's capture of its own search of the reader, which the page shows
    val cli = rootProject.file("docs/src/data/cli")
    systemProperty("docs.cli", cli.path)
    inputs.file(cli.resolve("docs/fuzz.md")).withPathSensitivity(PathSensitivity.RELATIVE)
    shouldRunAfter(tasks.test)
}
tasks.check { dependsOn(fuzzingSearches) }

// The rewriter's sources and reference in the published jars, beside the premain's.
tasks.withType<Jar>().matching { it.name == "sourcesJar" }.configureEach { from(classfile.allSource) }
tasks.javadoc {
    source(classfile.allJava)
    classpath += classfile.compileClasspath
}

// Published as io.proptastic:proptastic-agent (the root build has the rest).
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
