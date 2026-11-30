// proptastic, Java edition: forAll(…).example(…).check(…) inside plain @Test methods. The library
// needs only opentest4j, for its failure type; the tests use JUnit Jupiter and AssertJ.
//
// One set of conventions, enforced by the build rather than described, the same as mutastic's:
// see AGENTS.md for the principles each tool here holds the code to.
plugins {
    `java-library`
    // Google style, 2 spaces, 100 columns. Pinned to an exact version: a floating formatter makes
    // the diff depend on who ran it last.
    id("com.diffplug.spotless") version "8.10.4"
    id("net.ltgt.errorprone") version "4.1.0"
    checkstyle
    jacoco
}

group = "io.proptastic"
version = "0.1.0"

repositories {
    mavenCentral()
}

// Compiled on 25 with --release 17: checked against 17's API, and the checks that run inside the
// compiler (Error Prone needs 21 or later) run here too. The tests run on 17 itself, the oldest
// JDK proptastic supports.
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 17
}

dependencies {
    api(libs.opentest4j)

    testImplementation(libs.assertj)
    testImplementation(libs.jackson.databind)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.junit.jupiter.params)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// Every warning fails the build: a warning nobody acts on hides the next one.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.addAll(listOf("-Werror", "-Xlint:all"))
}
// Javadoc too, for the jar a release will publish beside the code. Except doclint's "missing"
// group, which wants a comment, @param and @return on everything public: comments here are sparse
// on purpose (AGENTS.md), and a sentence that repeats the signature is noise.
tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).apply {
        addBooleanOption("Xdoclint:all,-missing", true)
        addBooleanOption("Xwerror", true)
        addBooleanOption("quiet", true)
        // Since JDK 23 javadoc copies 4 MB of web fonts into every jar. Without them, browsers use
        // their own fonts.
        addBooleanOption("-no-fonts", true)
    }
}
// A doc comment that breaks the javadoc jar fails here, not at a release.
tasks.check { dependsOn(tasks.javadoc) }

// Correctness you didn't think to check.
dependencies {
    errorprone("com.google.errorprone:error_prone_core:2.50.0")
    // Null is a compile error in packages marked @NullMarked (JSpecify): every package is.
    errorprone("com.uber.nullaway:nullaway:0.14.2")
    // Annotations only: a project using proptastic needn't have them.
    compileOnly("org.jspecify:jspecify:1.0.1")
    testCompileOnly("org.jspecify:jspecify:1.0.1")
}
tasks.withType<JavaCompile>().configureEach {
    (options as ExtensionAware).extensions.configure<net.ltgt.gradle.errorprone.ErrorProneOptions> {
        // Off by default in Error Prone, on here because each holds one of AGENTS.md's
        // conventions, as in mutastic.
        error(
            "Varifier", // 11: `var` when the right-hand side names the type
            "IdentifierName", // 11: names read as words
            "ConstantPatternCompile", // a Pattern is compiled once, and named
            "ImmutableSetForContains",
            "StatementSwitchToExpressionSwitch",
            "MissingDefault",
            "RedundantOverride",
            "UnnecessaryStaticImport",
        )
        // Production code only: in a test, a null where a value belongs fails the test anyway.
        if (name.contains("Test")) {
            disable("NullAway")
        } else {
            error("NullAway")
            option("NullAway:OnlyNullMarked", "true")
            option("NullAway:JSpecifyMode", "true")
        }
    }
}

// The size and naming limits AGENTS.md sets, the same as mutastic's (config/checkstyle).
checkstyle {
    toolVersion = "14.3.0"
    configFile = rootProject.file("config/checkstyle/checkstyle.xml")
    maxWarnings = 0
}

// The sample is a build of its own, but it's code people read: held to the same layout.
spotless {
    java {
        target("src/**/*.java", "sample/src/**/*.java", "sample-maven/src/**/*.java", "spikes/**/*.java")
        googleJavaFormat("1.36.1") // 1.35 turns a wrapped `///` comment into a dangling `//`
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
    kotlinGradle {
        target("*.gradle.kts", "sample/*.gradle.kts")
        ktlint()
    }
}

// Every resolved version is written down (`gradle.lockfile`), so a build today and one next year
// get the same jars: `just lock` after changing a version.
dependencyLocking {
    lockAllConfigurations()
}
tasks.register("lockDependencies") {
    description = "Resolves every configuration, so --write-locks records them all."
    notCompatibleWithConfigurationCache("resolves configurations at execution")
    doFirst {
        require(gradle.startParameter.isWriteDependencyLocks) { "run with --write-locks" }
    }
    doLast {
        configurations.filter { it.isCanBeResolved }.forEach { it.resolve() }
    }
}

jacoco {
    toolVersion = "0.8.14"
}

fun Test.proptasticProperties() {
    systemProperties(
        System
            .getProperties()
            .filterKeys { (it as String).startsWith("proptastic.") }
            .mapKeys { it.key as String },
    )
}

tasks.withType<Test>().configureEach {
    // On 17, the oldest JDK a project using proptastic can have: what the library promises.
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }
}

tasks.test {
    useJUnitPlatform { excludeTags("failing") }
    // ContractTest reads them, so a change to either runs the tests again.
    inputs.file("contract/v1.json").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("VOCABULARY.md").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty(
        "proptastic.dir",
        layout.buildDirectory
            .dir("proptastic-test")
            .get()
            .asFile.path,
    )
    proptasticProperties()
    testLogging { showStandardStreams = true }
}

tasks.jacocoTestReport {
    reports {
        xml.required = true
        html.required = true
    }
}

// The floor is today's branch coverage (79.8%), on the way to a target of 85%: it
// rises as coverage does, and a change that drops it fails the build. It is never lowered to
// pass: a branch whose coverage depends on the machine gets a test instead.
tasks.jacocoTestCoverageVerification {
    violationRules {
        rule {
            limit {
                counter = "BRANCH"
                minimum = "0.79".toBigDecimal()
            }
        }
    }
}
tasks.check { dependsOn(tasks.jacocoTestReport, tasks.jacocoTestCoverageVerification) }

// The two showcase properties that fail on purpose, to show shrinking and the pin line: `just failing`.
tasks.register<Test>("failing") {
    description = "Runs the showcase properties that fail on purpose."
    group = "verification"
    testClassesDirs =
        sourceSets.test
            .get()
            .output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("failing") }
    ignoreFailures = true
    outputs.upToDateWhen { false }
    systemProperty("proptastic.replay", "false")
    proptasticProperties()
    testLogging {
        events("passed", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStackTraces = false
        showCauses = true
    }
}

// spikes/lean-oracle: the docs' bank checked against a Lean model of it (the README there). Its
// own source set and tasks, outside `check`'s tests: the property needs Lean, which CI doesn't
// install. `check` still compiles it and holds it to Checkstyle.
val leanOracleTest: SourceSet by sourceSets.creating {
    java.srcDir("spikes/lean-oracle/java")
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
configurations[leanOracleTest.implementationConfigurationName].extendsFrom(configurations.testImplementation.get())
configurations[leanOracleTest.runtimeOnlyConfigurationName].extendsFrom(configurations.testRuntimeOnly.get())
configurations[leanOracleTest.compileOnlyConfigurationName].extendsFrom(configurations.testCompileOnly.get())

// `lake build` checks the theorem and compiles the model to a program.
val leanModel by tasks.registering(Exec::class) {
    description = "Checks the Lean model's proof and compiles it."
    workingDir("spikes/lean-oracle/lean")
    commandLine("lake", "build")
    environment("PATH", System.getenv("PATH") + ":" + System.getProperty("user.home") + "/.elan/bin")
}

fun Test.againstTheLeanModel() {
    group = "verification"
    testClassesDirs = leanOracleTest.output.classesDirs
    classpath = leanOracleTest.runtimeClasspath
    dependsOn(leanModel)
    systemProperty("lean.oracle", file("spikes/lean-oracle/lean/.lake/build/bin/bank-oracle").path)
    systemProperty(
        "proptastic.dir",
        layout.buildDirectory
            .dir("proptastic-lean-oracle")
            .get()
            .asFile.path,
    )
    proptasticProperties()
    outputs.upToDateWhen { false }
    testLogging {
        events("passed", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStackTraces = false
        showCauses = true
        showStandardStreams = true
    }
}

tasks.register<Test>("leanOracle") {
    description = "Checks the docs' bank against the Lean model."
    againstTheLeanModel()
    useJUnitPlatform { excludeTags("failing") }
}

tasks.register<Test>("leanOracleFailing") {
    description = "Checks the bank with a planted bug against the Lean model: it fails on purpose."
    againstTheLeanModel()
    useJUnitPlatform { includeTags("failing") }
    ignoreFailures = true
    systemProperty("proptastic.replay", "false")
}
