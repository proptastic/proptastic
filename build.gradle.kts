import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import javax.inject.Inject
// proptastic, Java edition: forAll(…).example(…).check(…) inside plain @Test methods. The library
// needs only opentest4j, for its failure type; the tests use JUnit Jupiter and AssertJ.
//
// One set of conventions, enforced by the build rather than described, the same as mutastic's:
// see AGENTS.md for the principles each tool here holds the code to.
plugins {
    `java-library`
    // Google style, 2 spaces, 100 columns. Pinned to an exact version: a floating formatter makes
    // the diff depend on who ran it last.
    id("com.diffplug.spotless") version "8.12.0"
    id("net.ltgt.errorprone") version "4.1.0"
    checkstyle
    jacoco
    // Test-only: compiles src/kotlinTest, real Kotlin for any(…) to draw (kotlinTest below). The
    // library is Java and publishes no Kotlin: gradle.properties keeps the plugin's standard library
    // off every configuration but kotlinTest's.
    kotlin("jvm") version "2.2.21"
    // Maven Central: signing, the POM it requires, the sources and javadoc jars, and the Central
    // Portal's upload, for every module (below), as mutastic's are published.
    id("com.vanniktech.maven.publish.base") version "0.37.0"
    // The Maven plugin's descriptor, from its annotations, as mutastic's is made.
    id("org.gradlex.maven-plugin-development") version "1.0.3" apply false
    // The Gradle Plugin Portal, for `plugins { id("io.proptastic") }` without adding a repository.
    id("com.gradle.plugin-publish") version "2.2.1" apply false
}

group = "io.proptastic"
version = "1.4.0"
description =
    "Property-based testing for Java: say what must hold for every input, inside a plain @Test, " +
    "and proptastic finds the input where it doesn't, shrunk to the smallest."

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

    testImplementation(libs.archunit)
    testImplementation(libs.assertj)
    testImplementation(libs.jackson.databind)
    testImplementation(libs.json.schema.validator)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.junit.jupiter.params)
    testImplementation(libs.junit.platform.launcher)
}

// Every warning fails the build: a warning nobody acts on hides the next one.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.addAll(listOf("-Werror", "-Xlint:all"))
}
// Two modules, and what javac says of a module's exports is only that a caller may not have JSpecify's
// or Error Prone's annotations. That's meant: they're in no POM, and nothing needs them to run.
tasks.compileJava { options.compilerArgs.add("-Xlint:-exports") }
// Javadoc too, for the jar a release will publish beside the code. Except doclint's "missing"
// group, which wants @param and @return on everything public, and a sentence that repeats the
// signature is noise (AGENTS.md). That every public declaration has a comment at all is
// checkDocComments' to hold (below, the contract's D6).
val javadocFonts = file("src/javadoc/fonts.css")
tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).apply {
        addBooleanOption("Xdoclint:all,-missing", true)
        addBooleanOption("Xwerror", true)
        addBooleanOption("quiet", true)
        // Since JDK 23 javadoc copies 4 MB of web fonts into every jar. Without them, browsers use
        // their own fonts: the system's, by a stylesheet, as the default falls back to a serif.
        addBooleanOption("-no-fonts", true)
        addFileOption("-add-stylesheet", javadocFonts)
    }
    inputs.file(javadocFonts)
}

// Public isn't always promised: what @Internal marks is for proptastic's own jars, and most of the
// exported io.proptastic.core is. Javadoc leaves out what its own @hidden tag marks, so it reads a
// copy of the sources that has the tag wherever they have the annotation, and one mark does.
val javadocSources by tasks.registering(Sync::class) {
    description = "Copies the sources for javadoc, with what's @Internal marked @hidden."
    val copies = layout.buildDirectory.dir("javadocSources")
    from(sourceSets.main.get().java)
    into(copies)
    val marked = Regex("(?m)^ *@Internal\\b")
    val commented = Regex("(?m)^( *)(///.*|.*\\*/)\\n(?= *@Internal\\b)")
    doLast {
        copies.get().asFile.walk().filter { it.extension == "java" }.forEach { file ->
            val source = file.readText()
            val hidden =
                commented.replace(source) { comment ->
                    val (indent, end) = comment.destructured
                    if (end.startsWith("///")) {
                        "$indent$end\n$indent///\n$indent/// @hidden\n"
                    } else {
                        "$indent${end.removeSuffix("*/")}\n$indent * @hidden */\n"
                    }
                }
            if (marked.findAll(source).count() != commented.findAll(source).count()) {
                throw GradleException("$file: @Internal goes straight after the doc comment, so javadoc can hide it")
            }
            file.writeText(hidden)
        }
    }
}
tasks.javadoc {
    setSource(javadocSources)
    include("**/*.java")
    options.overview("src/javadoc/overview.html")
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
    // @FormatMethod on Plain.format, so Error Prone checks each format string as it checked
    // formatted(…): annotations only, like JSpecify's.
    compileOnly("com.google.errorprone:error_prone_annotations:2.50.0")
    // RunningTestListener hears which class a test runs in: only a project that runs its tests on
    // JUnit's Platform has it, and only there is it loaded.
    compileOnly(platform(libs.junit.bom))
    compileOnly(libs.junit.platform.launcher)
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

// The samples are builds of their own, but they're code people read: held to the same layout.
spotless {
    java {
        target(
            "src/**/*.java",
            "agent/src/**/*.java",
            "fuzz/src/**/*.java",
            "internet/src/**/*.java",
            "commands/src/**/*.java",
            "gradle-plugin/src/**/*.java",
            "maven-plugin/src/**/*.java",
            "sample-maven/src/**/*.java",
            "sample-frameworks/*/src/**/*.java",
        )
        // proptastic-rs's fixtures are copied byte for byte: the CLI's goldens quote their lines
        targetExclude("src/docs/**/*.java", "commands/src/test/fixtures/**")
        googleJavaFormat("2.0.0") // 1.35 turns a wrapped `///` comment into a dangling `//`
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
    // The docs' examples, the same but for javadoc: a page's code column fits 72 columns, which
    // DocsTest holds the snippets to, and google-java-format would fill a comment out to 100.
    format("docsJava", com.diffplug.gradle.spotless.JavaExtension::class.java) {
        target("src/docs/**/*.java")
        googleJavaFormat("2.0.0").formatJavadoc(false)
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
    kotlinGradle {
        target(
            "*.gradle.kts",
            "kotlin/*.gradle.kts",
            "agent/*.gradle.kts",
            "fuzz/*.gradle.kts",
            "internet/*.gradle.kts",
            "commands/*.gradle.kts",
            "gradle-plugin/*.gradle.kts",
            "sample-frameworks/*/*.gradle.kts",
        )
        ktlint()
    }
    kotlin {
        target("src/kotlinTest/**/*.kt", "kotlin/src/**/*.kt", "sample-frameworks/*/src/**/*.kt")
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
    // The goldens are plain text, whatever FORCE_COLOR the shell running the build has. The tests
    // of colour say where it's on themselves.
    environment("NO_COLOR", "1")
}

// Every test gets folders of its own for what proptastic saves and reads back, and starts from the
// settings its JVM started with: OwnFolders, which src/isolation's junit-platform.properties
// registers. Each test source set here and in the modules has it, so no test reads what another,
// an earlier run or a run against a mutant left (LeftoversTest, scripts/test-twice.sh).
val isolation = file("src/isolation")
val tiers = file("src/tiers/java")
sourceSets.test {
    java.srcDir(isolation.resolve("java"))
    resources.srcDir(isolation.resolve("resources"))
    // UnitTierTest, which holds this suite to the unit tier's rule.
    java.srcDir(tiers)
}

// Two tiers of tests (AGENTS.md's "Test tiers"). `test` is the unit tier: no child process, no
// network, no waiting on the wall clock, which UnitTierTest (src/tiers) holds every module's unit
// suite to. `integrationTest` is the rest, in src/integrationTest/java: TLC, models' processes,
// Gradle and Maven builds, fuzz's worker, threads on a real schedule and timed waits. It sees the
// unit tier's classes, so a fixture is written once. `check` runs both.
fun Project.integrationTier() {
    val suite =
        the<TestingExtension>().suites.register<JvmTestSuite>("integrationTest") {
            dependencies { implementation(project()) }
            targets.all { testTask.configure { shouldRunAfter(tasks.named("test")) } }
        }
    val unit = the<SourceSetContainer>()["test"]
    val integration = the<SourceSetContainer>()["integrationTest"]
    dependencies.add(integration.implementationConfigurationName, unit.output)
    configurations[integration.implementationConfigurationName].extendsFrom(configurations[unit.implementationConfigurationName])
    configurations[integration.runtimeOnlyConfigurationName].extendsFrom(configurations[unit.runtimeOnlyConfigurationName])
    configurations[integration.compileOnlyConfigurationName].extendsFrom(configurations[unit.compileOnlyConfigurationName])
    tasks.named("check") { dependsOn(suite.map { it.targets.map { target -> target.testTask } }) }
}
integrationTier()
subprojects {
    plugins.withId("java") {
        the<SourceSetContainer>()["test"].java.srcDir(tiers)
        dependencies { "testImplementation"(rootProject.libs.archunit) }
        if (file("src/integrationTest/java").isDirectory) {
            integrationTier()
        }
    }
}

// Both tiers as one suite, which mutastic runs against each mutant (.github/workflows/mutants.yml,
// --suite=allTests): until the unit tier catches as much on its own, a mutant still meets every
// test. The same files as the two suites, compiled together; nothing else runs it, and Checkstyle
// has checked them there.
val allTests: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
    java.srcDirs("src/test/java", "src/integrationTest/java", isolation.resolve("java"))
    resources.srcDirs("src/test/resources", "src/integrationTest/resources", isolation.resolve("resources"))
}
configurations[allTests.implementationConfigurationName].extendsFrom(configurations.testImplementation.get())
configurations[allTests.runtimeOnlyConfigurationName].extendsFrom(configurations.testRuntimeOnly.get())
configurations[allTests.compileOnlyConfigurationName].extendsFrom(configurations.testCompileOnly.get())
tasks.named("checkstyleAllTests") { enabled = false }
// Test code to Error Prone, as the suites' own are.
tasks.named<JavaCompile>(allTests.compileJavaTaskName) {
    (options as ExtensionAware).extensions.configure<net.ltgt.gradle.errorprone.ErrorProneOptions> {
        isCompilingTestOnlyCode = true
    }
}
val allTestsRun =
    tasks.register<Test>("allTests") {
        description = "Runs both tiers of tests as one suite, as mutastic runs them against a mutant."
        group = "verification"
        testClassesDirs = allTests.output.classesDirs
        classpath = allTests.runtimeClasspath
    }

// What every tier's run reads and is given.
tasks.withType<Test>().matching { it.name in setOf("test", "integrationTest", "allTests") }.configureEach {
    useJUnitPlatform { excludeTags("failing") }
    // ContractTest reads them, so a change to either runs the tests again.
    inputs.file("contract/v1.json").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("VOCABULARY.md").withPathSensitivity(PathSensitivity.RELATIVE)
    // InternalTest holds the API reference to what @Internal leaves public.
    inputs.file("docs/src/data/api.json").withPathSensitivity(PathSensitivity.RELATIVE)
    // BoundNamesTest compares with the contract's model where this names it, and is skipped where it
    // doesn't, so a run that skipped it isn't up to date once it does.
    inputs.property("serve", providers.environmentVariable("PROPTASTIC_TEST_SERVE").orElse(""))
    proptasticProperties()
    testLogging { showStandardStreams = true }
}

// The docs' reference of the API, from its own doc comments, as mutastic's is: a doclet, in a
// source set of its own that ships nowhere, writes docs/src/data/api.json, which the site renders.
// Committed, so the docs build needs no Java; check fails while the copy and the comments
// disagree, or while a public type or member of the API has no comment. The packages a test is
// written against: io.proptastic, its bounds and its serials, not core's or generate's internals.
val doclet by sourceSets.creating
dependencies {
    "docletCompileOnly"("org.jspecify:jspecify:1.0.1")
}
tasks.named<JavaCompile>(doclet.compileJavaTaskName) {
    // It runs javadoc on the JDK it's built for, and uses that JDK's language.
    options.release = 25
}
val apiModel = file("docs/src/data/api.json")
val writeApiModel by tasks.registering(JavaExec::class) {
    description = "Writes the docs' model of the API to build/docs."
    classpath = doclet.runtimeClasspath
    mainClass = "io.proptastic.docs.ApiModel"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    val out = layout.buildDirectory.file("docs/api.json")
    val packages =
        listOf(
            "src/main/java/io/proptastic",
            "src/main/java/io/proptastic/bounds",
            "src/main/java/io/proptastic/serials",
            "src/main/java/io/proptastic/paths",
        ).map(::file)
    inputs.files(packages.map { fileTree(it) { include("*.java") } })
    outputs.file(out)
    argumentProviders.add {
        listOf(
            out.get().asFile.absolutePath,
            (sourceSets.main.get().output + sourceSets.main.get().compileClasspath).asPath,
        ) + packages.map { it.absolutePath }
    }
}
tasks.register<Copy>("exportApiModel") {
    description = "Writes the docs' model of the API to docs/src/data."
    from(writeApiModel)
    into(apiModel.parentFile)
}
val checkApiModel by tasks.registering {
    description = "Fails when docs/src/data/api.json isn't what the API's comments say."
    val written = writeApiModel.map { it.outputs.files.singleFile }
    inputs.files(written, apiModel)
    doLast {
        if (!apiModel.exists() || apiModel.readText() != written.get().readText()) {
            throw GradleException("docs/src/data/api.json is out of date: ./gradlew exportApiModel")
        }
    }
}
tasks.check { dependsOn(checkApiModel) }

// Every declaration the Javadoc shows has a doc comment (the contract's D6), in what each module
// publishes: its main sources. Checkstyle can't hold it, as it reads only `/** … */` and the API's
// comments are Markdown, `///` (decision 186); DocComments reads them as javac does, on the JDK
// whose javac knows both.
val publishedSources =
    listOf("", "agent/", "commands/", "fuzz/", "gradle-plugin/", "internet/", "maven-plugin/")
        .map { file("${it}src/main/java") }
val checkDocComments by tasks.registering(JavaExec::class) {
    description = "Fails when a public declaration of a published module has no doc comment."
    group = "verification"
    classpath = doclet.runtimeClasspath
    mainClass = "io.proptastic.docs.DocComments"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    inputs.files(publishedSources.map { fileTree(it) { include("**/*.java") } })
    val checked = layout.buildDirectory.file("docComments/checked")
    outputs.file(checked)
    argumentProviders.add { publishedSources.map { it.absolutePath } }
    doLast { checked.get().asFile.writeText("") }
}
tasks.check { dependsOn(checkDocComments) }

// One Unicode version for escaping (decision 101): which characters a value, a pin line or an event
// escapes is the contract's `escaping`, Unicode 16.0.0's general categories, not the data of the
// JDK a test happens to run on (17 knows Unicode 13). The table is written from the data of the
// JDK Gradle runs on, 25, whose Unicode is 16.0; `check` fails when it isn't what that data says.
val escapedTable = file("src/main/resources/io/proptastic/core/escaped.txt")

fun hex(point: Int) = Integer.toHexString(point).uppercase().padStart(4, '0')

fun escapedRanges(): String {
    val feature = Runtime.version().feature()
    if (feature != 24 && feature != 25) {
        throw GradleException("escaped.txt is Unicode 16.0's, which JDK 24 and 25 have; Gradle runs on $feature")
    }
    val categories =
        setOf(
            Character.CONTROL,
            Character.FORMAT,
            Character.SURROGATE,
            Character.PRIVATE_USE,
            Character.UNASSIGNED,
            Character.LINE_SEPARATOR,
            Character.PARAGRAPH_SEPARATOR,
        ).map { it.toInt() }
    val out = StringBuilder()
    out.append("# The code points proptastic escapes, as ranges of hex, first and last: Unicode\n")
    out.append("# 16.0.0's Cc, Cf, Cs, Co, Cn, Zl and Zp. Written by ./gradlew writeEscapedTable.\n")
    var first = -1
    for (point in 0..0x110000) {
        val escaped = point <= 0x10FFFF && Character.getType(point) in categories
        if (escaped && first < 0) {
            first = point
        } else if (!escaped && first >= 0) {
            out
                .append(hex(first))
                .append(' ')
                .append(hex(point - 1))
                .append('\n')
            first = -1
        }
    }
    return out.toString()
}
tasks.register("writeEscapedTable") {
    description = "Writes the table of what proptastic escapes, from Unicode 16.0's data."
    outputs.file(escapedTable)
    doLast { escapedTable.writeText(escapedRanges()) }
}
val checkEscapedTable by tasks.registering {
    description = "Fails when the table of what proptastic escapes isn't Unicode 16.0's."
    inputs.file(escapedTable)
    doLast {
        if (escapedTable.readText() != escapedRanges()) {
            throw GradleException("src/main/resources/io/proptastic/core/escaped.txt is out of date: ./gradlew writeEscapedTable")
        }
    }
}
tasks.check { dependsOn(checkEscapedTable) }

// One Unicode version for a near draw's case swap (decision 171), as for escaping: the contract's
// `strings.casePairs`, Unicode 16.0.0's, written from the data of the JDK Gradle runs on, never
// read from the JDK a test runs on, so a seed draws the same on every JDK.
val casePairsTable = file("src/main/resources/io/proptastic/case-pairs.txt")

fun casePairs(): String {
    val feature = Runtime.version().feature()
    if (feature != 24 && feature != 25) {
        throw GradleException("case-pairs.txt is Unicode 16.0's, which JDK 24 and 25 have; Gradle runs on $feature")
    }
    val upper = Character.UPPERCASE_LETTER.toInt()
    val lower = Character.LOWERCASE_LETTER.toInt()
    val out = StringBuilder()
    out.append("# The letters a near draw swaps the case of, each beside its other case, in hex: Unicode\n")
    out.append("# 16.0.0's Lu and Ll whose simple case mapping is one letter of the other, mapping back.\n")
    out.append("# Written by ./gradlew writeCasePairsTable (decision 171).\n")
    for (point in 0..0x10FFFF) {
        val type = Character.getType(point)
        val other =
            when (type) {
                lower -> Character.toUpperCase(point)
                upper -> Character.toLowerCase(point)
                else -> continue
            }
        val back = if (type == lower) Character.toLowerCase(other) else Character.toUpperCase(other)
        if (other != point && Character.getType(other) == upper + lower - type && back == point) {
            out
                .append(hex(point))
                .append(' ')
                .append(hex(other))
                .append('\n')
        }
    }
    return out.toString()
}
tasks.register("writeCasePairsTable") {
    description = "Writes the table of letters a near draw swaps the case of, from Unicode 16.0's data."
    outputs.file(casePairsTable)
    doLast { casePairsTable.writeText(casePairs()) }
}
val checkCasePairsTable by tasks.registering {
    description = "Fails when the table of letters a near draw swaps isn't Unicode 16.0's."
    inputs.file(casePairsTable)
    doLast {
        if (casePairsTable.readText() != casePairs()) {
            throw GradleException("src/main/resources/io/proptastic/case-pairs.txt is out of date: ./gradlew writeCasePairsTable")
        }
    }
}
tasks.check { dependsOn(checkCasePairsTable) }

// What times the library's run of a property, scenario by scenario, each in a JVM of its own: the
// scenarios every edition times by the same names (`just bench`).
val bench: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().runtimeClasspath
}
tasks.register<JavaExec>("bench") {
    description = "Times the library's run of a property, scenario by scenario."
    group = "verification"
    classpath = bench.runtimeClasspath
    mainClass = "bench.Bench"
}

// The docs' examples, compiled and run by the build: every claim a page makes is checked by
// running it. DocsTest holds each page's code blocks (docs/src/content/docs) to the code here,
// and each failure a page shows to the failure the property prints.
val docs: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
    java.srcDir(isolation.resolve("java"))
    resources.srcDir(isolation.resolve("resources"))
}
configurations[docs.implementationConfigurationName].extendsFrom(configurations.testImplementation.get())
configurations[docs.runtimeOnlyConfigurationName].extendsFrom(configurations.testRuntimeOnly.get())
configurations[docs.compileOnlyConfigurationName].extendsFrom(configurations.testCompileOnly.get())
// The docs' step builders (@StepBuilder), generated by proptastic's own processor, as a project
// using it would have it on its annotation processor path.
dependencies { docs.annotationProcessorConfigurationName(sourceSets.main.get().output) }
// The docs' examples of a type from another library: test-only, for the docs' own source set.
dependencies {
    docs.implementationConfigurationName(libs.joda.time)
    docs.implementationConfigurationName(libs.joda.money)
    // The internet module's words, which its doc comments' examples use.
    docs.implementationConfigurationName(project(":proptastic-internet"))
}
tasks.named<JavaCompile>(docs.compileJavaTaskName) {
    // -Xlint:processing warns of every annotation no processor claims, JUnit's included, once any
    // processor runs. Claiming them isn't the processor's to do (Error Prone's
    // DoNotClaimAnnotations), so that one lint is off where the processor runs.
    options.compilerArgs.add("-Xlint:-processing")
}

// The API reference's examples, held to a run as the site's code is (the contract's D9, decision
// 186): Examples writes each ```java block in a doc comment of the library's main sources as a test
// of this source set, which docsTest runs beside DocsTest. Written from the comments on every build,
// never by hand, so an example can't drift from what runs; and it fails while a word of the
// vocabulary has no example.
val writeDocExamples by tasks.registering(JavaExec::class) {
    description = "Writes each example in the library's doc comments as a test of the docs' source set."
    classpath = doclet.runtimeClasspath
    mainClass = "io.proptastic.docs.Examples"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    val commented = listOf(file("src/main/java"), file("internet/src/main/java"))
    inputs.files(commented.map { fileTree(it) { include("**/*.java") } })
    inputs.file("contract/v1.json")
    val out = layout.buildDirectory.dir("generated/sources/docExamples/java")
    outputs.dir(out)
    doFirst { delete(out) }
    argumentProviders.add {
        listOf(out.get().asFile.absolutePath, file("contract/v1.json").absolutePath) +
            commented.map { it.absolutePath }
    }
}
docs.java.srcDir(writeDocExamples)

val docsTest by tasks.registering(Test::class) {
    description = "Runs the docs' examples, and checks the pages show what they print."
    group = "verification"
    testClassesDirs = docs.output.classesDirs
    classpath = docs.runtimeClasspath
    // A property tagged warns passes, and DocsTest runs it to hold what it warns of to its page.
    useJUnitPlatform { excludeTags("failing", "warns") }
    inputs.dir("docs/src/content").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("src/docs/java").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("docs/src/data/cli").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("docs.dir", file("docs/src/content/docs").path)
    // the CLI's declarations, pinned from proptastic-rs, which CommandLinesTest holds the pages to
    systemProperty("docs.cli", file("docs/src/data/cli").path)
    // The Rust edition's snippets and captures, pinned from proptastic-rs's docs crate, which
    // RustEditionTest holds the pages' names to.
    inputs.dir("docs/src/data/rust").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("docs.rust", file("docs/src/data/rust").path)
    // The Swift edition's, pinned from proptastic-swift's docs package, which SwiftEditionTest
    // holds the pages' names to.
    inputs.dir("docs/src/data/swift").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("docs.swift", file("docs/src/data/swift").path)
    // The C# edition's, pinned from proptastic-dotnet's docs project, which CSharpEditionTest
    // holds the pages' names to.
    inputs.dir("docs/src/data/csharp").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("docs.csharp", file("docs/src/data/csharp").path)
    // The CLI's installers, pinned from proptastic-rs too, as the site serves them (InstallersTest).
    inputs.dir("docs/public").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("docs.public", file("docs/public").path)
    systemProperty("docs.source", file("src/docs/java").path)
    // proptastic-kotlin's tests, where the Kotlin snippets live.
    systemProperty("docs.kotlin", file("kotlin/src/test/kotlin").path)
    // proptastic-agent's test kit, where the races in plain code live, in both its tiers, and the
    // captures it writes.
    systemProperty("docs.agent", file("agent/src").path)
    inputs.dir("agent/src/test/java").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("agent/src/integrationTest/java").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("agent/captures").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("kotlin/src/test/kotlin").withPathSensitivity(PathSensitivity.RELATIVE)
    // The TLA+ specs and the Lean model the guides show, the graphs and the verdicts TLC found.
    inputs
        .files(fileTree("models") { exclude("lean/.lake/**") })
        .withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("docs.models", file("models").path)
    // A capture is a file a real run wrote, named from the repository's root.
    systemProperty("docs.root", projectDir.path)
    // The contract, whose provisional words the domains catalogue marks.
    inputs.file("contract/v1.json").withPathSensitivity(PathSensitivity.RELATIVE)
    // The version the samples, the README and versions.ts must agree on (VersionsTest).
    systemProperty("proptastic.version", project.version.toString())
    // Failures stack at 80 columns, as narrow as a page's code column allows, so fewer wrap.
    environment("COLUMNS", "80")
    // A page that runs a test with PROPTASTIC_TRIES=… set shows the rerun line that keeps it, so
    // its run sets the variable in this JVM's environment (src/docs/java/howsure/Environment).
    jvmArgs("--add-opens=java.base/java.util=ALL-UNNAMED")
    // What the generated pages render, such as settings.json from the Setting table. It's checked
    // against the code, or with -Pdocs.write=true (`just docs-output`) written again from it.
    inputs.files(fileTree("docs/src/data")).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("docs.data", file("docs/src/data").path)
    systemProperty("docs.write", providers.gradleProperty("docs.write").getOrElse("false"))
    // The frameworks' builds, and what scripts/frameworks.sh captured them printing.
    inputs
        .files(
            fileTree("sample-frameworks") {
                exclude("**/build/**", "**/target/**", "**/.gradle/**", "**/.kotlin/**")
            },
        ).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("docs.samples", file("sample-frameworks").path)
    proptasticProperties()
    shouldRunAfter(tasks.test)
}
tasks.check { dependsOn(docsTest) }

// Kotlin's classes as Kotlin compiles them, drawn by any(…): data classes, objects and sealed
// classes. Test-only; the Kotlin compiler runs on 17, the JDK the tests run on, since this Kotlin
// can't read 25's classes.
val kotlinTest: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
    java.srcDir(isolation.resolve("java"))
    resources.srcDir(isolation.resolve("resources"))
}
configurations[kotlinTest.implementationConfigurationName].extendsFrom(configurations.testImplementation.get())
configurations[kotlinTest.runtimeOnlyConfigurationName].extendsFrom(configurations.testRuntimeOnly.get())
dependencies {
    "kotlinTestImplementation"(libs.kotlin.stdlib)
}
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile>().configureEach {
    kotlinJavaToolchain.toolchain.use(javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) })
    compilerOptions.jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
}
// Its Java side, OwnFolders alone, matches the Kotlin side's target, which Gradle checks.
tasks.named<JavaCompile>(kotlinTest.compileJavaTaskName) { options.release = 17 }

val kotlinTestRun by tasks.registering(Test::class) {
    description = "Runs any(…) on classes the Kotlin compiler wrote."
    group = "verification"
    testClassesDirs = kotlinTest.output.classesDirs
    classpath = kotlinTest.runtimeClasspath
    useJUnitPlatform()
    proptasticProperties()
    shouldRunAfter(tasks.test)
}
tasks.check { dependsOn(kotlinTestRun) }

// Coverage is both tiers': a branch only an integration test reaches is still covered.
tasks.jacocoTestReport {
    dependsOn(tasks.named("integrationTest"))
    executionData(layout.buildDirectory.file("jacoco/integrationTest.exec"))
    reports {
        xml.required = true
        html.required = true
    }
}

// The floor is today's branch coverage (79.8%), on the way to a target of 85%: it
// rises as coverage does, and a change that drops it fails the build. It is never lowered to
// pass: a branch whose coverage depends on the machine gets a test instead.
tasks.jacocoTestCoverageVerification {
    dependsOn(tasks.named("integrationTest"))
    executionData(layout.buildDirectory.file("jacoco/integrationTest.exec"))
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

// TLC, the TLA+ model checker, pinned by version and checksum: it checks the docs' spec and dumps
// the state graph a stateful test follows (`spec(…)`). Gradle runs it only when the spec or its
// config changes, and `check` fails when the graph the docs read isn't the one TLC dumps.
val tlaToolsVersion = "1.7.4"
val tlaToolsSha256 = "936a262061c914694dfd669a543be24573c45d5aa0ff20a8b96b23d01e050e88"
val tlaTools = layout.buildDirectory.file("tools/tla2tools-$tlaToolsVersion.jar")

val fetchTlaTools by tasks.registering {
    description = "Fetches TLC, the TLA+ model checker, and checks its checksum."
    outputs.file(tlaTools)
    doLast {
        val jar = tlaTools.get().asFile
        if (!jar.exists()) {
            jar.parentFile.mkdirs()
            uri("https://github.com/tlaplus/tlaplus/releases/download/v$tlaToolsVersion/tla2tools.jar")
                .toURL()
                .openStream()
                .use { input -> jar.outputStream().use { input.copyTo(it) } }
        }
        val sha256 =
            MessageDigest
                .getInstance("SHA-256")
                .digest(jar.readBytes())
                .joinToString("") { "%02x".format(it) }
        check(sha256 == tlaToolsSha256) { "tla2tools.jar's sha256 is $sha256, not the pinned $tlaToolsSha256" }
    }
}

// A failure that doesn't follow a spec runs TLC to check the spec's invariants on the state the
// code reached (PROPTASTIC_TLC), so the tests hold what it says, and the docs' captures show it.
tasks.withType<Test>().configureEach {
    dependsOn(fetchTlaTools)
    inputs.file(tlaTools)
    systemProperty("proptastic.tlc", tlaTools.get().asFile.path)
}

// Where models go, as `spec("Reserve", …)` and `lean("Trading")` look for them: TLA+ specs in
// models/tla, a Lake project in models/lean. A spec with a config of its own name beside it,
// Reserve.tla and Reserve.cfg, is one a stateful test follows: TLC checks it by that config and
// dumps its state graph, Reserve.dot, which the test reads. Nothing here names a model, so one
// added there is checked with no change to the build.
val tlaModels = layout.projectDirectory.dir("models/tla")
val followedSpecs =
    tlaModels.asFile
        .listFiles { file -> file.extension == "cfg" }
        .orEmpty()
        .map { it.nameWithoutExtension }
        .filter { tlaModels.file("$it.tla").asFile.exists() }
        .sorted()

val followedSpec by tasks.registering {
    description = "Writes each docs spec with the history variable a stateful test follows it by."
    group = "verification"
}

val tlc by tasks.registering {
    description = "Model-checks each docs spec a stateful test follows, and dumps its state graph."
    group = "verification"
}

val tlcCheck by tasks.registering {
    description = "Fails when a state graph the docs read isn't the one TLC dumps."
    group = "verification"
}
tasks.check { dependsOn(tlcCheck) }

followedSpecs.forEach { module ->
    val followed = layout.buildDirectory.dir("tlc-followed/$module")
    val written =
        tasks.register<JavaExec>("followedSpec$module") {
            description = "Writes $module.tla with the history variable a stateful test follows it by."
            inputs.files(fileTree(tlaModels) { include("*.tla", "$module.cfg") })
            outputs.dir(followed)
            classpath(sourceSets.main.map { it.runtimeClasspath })
            mainClass.set("io.proptastic.tla.Followed")
            args("models/tla/$module.tla", "models/tla/$module.cfg", followed.get().asFile.path)
        }
    followedSpec { dependsOn(written) }
    val out = layout.buildDirectory.dir("tlc/$module")
    val checked =
        tasks.register<JavaExec>("tlc$module") {
            description = "Model-checks $module.tla, as a stateful test follows it, and dumps its graph."
            dependsOn(fetchTlaTools)
            inputs.files(written)
            outputs.dir(out)
            classpath(tlaTools)
            mainClass.set("tlc2.TLC")
            // The module EXTENDS the spec, which TLC finds on its library path.
            jvmArgs("-DTLA-Library=" + tlaModels.asFile.path)
            workingDir = followed.get().asFile
            // ${module}Graph stops TLC past the states a graph worth committing has: then there's
            // no graph, and a test follows the spec by TLC traces.
            args(
                "-deadlock",
                "-workers",
                "1",
                "-fp",
                "1",
                "-metadir",
                out
                    .get()
                    .dir("states")
                    .asFile.path,
                "-config",
                "${module}Graph.cfg",
                "-dump",
                "dot,actionlabels",
                out
                    .get()
                    .file(module)
                    .asFile.path,
                "${module}Graph",
            )
            val printed = ByteArrayOutputStream()
            standardOutput = printed
            isIgnoreExitValue = true
            doLast {
                val dumped = out.get().file("$module.dot").asFile
                if (printed.toString().contains("Invariant FollowedStates is violated")) {
                    dumped.delete()
                } else {
                    check(executionResult.get().exitValue == 0) { "TLC couldn't check $module.tla:\n$printed" }
                }
            }
        }
    tlc { dependsOn(checked) }
    val compared =
        tasks.register("tlcCheck$module") {
            description = "Fails when models/tla/$module.dot isn't the graph TLC dumps, or is there with none."
            dependsOn(checked)
            val dumped = out.map { it.file("$module.dot") }
            val committed = file("models/tla/$module.dot")
            inputs.files(dumped, committed)
            doLast {
                val lines = { path: File -> if (path.exists()) path.readLines().sorted() else null }
                check(lines(dumped.get().asFile) == lines(committed)) {
                    if (dumped.get().asFile.exists()) {
                        "models/tla/$module.dot isn't what TLC dumps: copy build/tlc/$module/$module.dot over it"
                    } else {
                        "models/tla/$module.tla has more than 10,000 states, so it has no graph: delete models/tla/$module.dot"
                    }
                }
            }
        }
    tlcCheck { dependsOn(compared) }
}

// The designs the walkthrough guide compares, each a config of the same spec (models/tla/designs):
// TLC checks each, and keeps what it found without its timings, the verdict and, when a check
// fails, the steps that break it. Gradle runs it only when the spec or a config changes, and
// `check` fails when the verdicts the page shows aren't what TLC finds.
abstract class TlcDesigns
    @Inject
    constructor(
        private val exec: ExecOperations,
    ) : DefaultTask() {
        /** The specs' directory: each config's first line names its module, `\* module: Lock`. */
        @get:InputDirectory
        @get:PathSensitive(PathSensitivity.RELATIVE)
        abstract val specs: DirectoryProperty

        @get:InputFiles
        @get:PathSensitive(PathSensitivity.RELATIVE)
        abstract val configs: ConfigurableFileCollection

        @get:Classpath
        abstract val tools: ConfigurableFileCollection

        @get:OutputDirectory
        abstract val verdicts: DirectoryProperty

        @TaskAction
        fun checkEach() {
            val out = verdicts.get().asFile
            out.listFiles()?.forEach { it.delete() }
            val summary =
                configs.files.sortedBy { it.nameWithoutExtension }.joinToString("") { config ->
                    val verdict = verdict(config, run(config))
                    File(out, config.nameWithoutExtension + ".txt").writeText(verdict)
                    // A run, `-run.cfg`, asks TLC for an example of the design at work: no verdict.
                    if (config.nameWithoutExtension.endsWith("-run")) {
                        ""
                    } else {
                        "%-19s %s\n".format(config.nameWithoutExtension + ":", verdict.lineSequence().first())
                    }
                }
            File(out, "summary.txt").writeText(summary)
        }

        private fun run(config: File): String {
            val printed = ByteArrayOutputStream()
            val result =
                exec.javaexec {
                    classpath(tools)
                    mainClass.set("tlc2.TLC")
                    jvmArgs("-XX:+UseParallelGC")
                    workingDir = specs.get().asFile
                    // TLC checks for deadlock unless told not to: a config that asks for the
                    // check, `\\* check: deadlock`, gets it, and the others don't.
                    val deadlock = config.readText().contains("\\* check: deadlock")
                    args(
                        listOfNotNull(if (deadlock) null else "-deadlock") +
                            listOf("-workers", "1", "-fp", "1", "-difftrace"),
                    )
                    args(
                        "-metadir",
                        File(temporaryDir, config.nameWithoutExtension).path,
                        "-config",
                        config.path,
                        module(config),
                    )
                    standardOutput = printed
                    isIgnoreExitValue = true
                }
            // 0: no error found; 11: a deadlock reached; 12: an invariant violated; 13: a temporal
            // property violated. Any other exit is TLC failing to check at all, such as a spec
            // that doesn't parse.
            check(result.exitValue in setOf(0, 11, 12, 13)) {
                "TLC couldn't check ${config.name} (exit ${result.exitValue}):\n$printed"
            }
            return printed.toString()
        }

        private fun module(config: File): String =
            Regex("""^\\\* module: (\w+)""").find(config.readText())?.groupValues?.get(1)
                ?: throw GradleException("${config.name} doesn't name its module: \\* module: Lock")

        /**
         * What TLC found, from its verdict to the count of states it checked, without the lines
         * that change from run to run: progress, timings and the fingerprint estimate.
         */
        private fun verdict(
            config: File,
            printed: String,
        ): String {
            val lines = printed.lines()
            val start =
                lines.indexOfFirst { it.startsWith("Error:") || it.startsWith("Model checking completed") }
            val end = lines.indexOfFirst { Regex("""\d+ states generated, .*""").matches(it) }
            check(start in 0..<end) { "TLC printed no verdict for ${config.name}:\n$printed" }
            val timed = listOf("Progress(", "Checking ", "Finished checking", "  ")
            return lines
                .subList(start, end + 1)
                .filterNot { line -> timed.any { line.startsWith(it) } }
                .joinToString("\n", postfix = "\n")
        }
    }

val tlcDesigns by tasks.registering(TlcDesigns::class) {
    description = "Model-checks each design the walkthrough compares, keeping what TLC found."
    group = "verification"
    dependsOn(fetchTlaTools)
    specs = tlaModels
    configs.from(fileTree("models/tla/designs") { include("*.cfg") })
    tools.from(tlaTools)
    verdicts = layout.buildDirectory.dir("tlc-designs")
}

val tlcDesignsCheck by tasks.registering {
    description = "Fails when the verdicts the walkthrough shows aren't what TLC finds."
    group = "verification"
    val found = tlcDesigns.flatMap { it.verdicts }
    val shown = fileTree("models/tla/designs") { include("*.txt") }
    inputs.dir(found)
    inputs.files(shown)
    doLast {
        val text = { dir: File ->
            dir
                .listFiles()
                .orEmpty()
                .filter { it.extension == "txt" }
                .associate { it.name to it.readText() }
        }
        val tlc = text(found.get().asFile)
        val page = text(file("models/tla/designs"))
        val differ = (tlc.keys + page.keys).filter { tlc[it] != page[it] }.sorted()
        check(differ.isEmpty()) {
            "models/tla/designs/ isn't what TLC finds for $differ: copy build/tlc-designs/*.txt over it, " +
                "and read the diff"
        }
    }
}
tasks.check { dependsOn(tlcDesignsCheck) }

// Lean, pinned by models/lean/lean-toolchain: `lake build` checks the walkthrough's proofs and
// builds the model its property follows (lean("Trading")). It runs only when the Lean sources
// change. A stamp in the build holds their hash, so a build whose .lake was restored from a cache,
// as CI's is, skips it too, and needs no Lean.
abstract class LakeBuild
    @Inject
    constructor(
        private val exec: ExecOperations,
    ) : DefaultTask() {
        @get:InputFiles
        @get:PathSensitive(PathSensitivity.RELATIVE)
        abstract val sources: ConfigurableFileCollection

        @get:Internal
        abstract val lakeProject: DirectoryProperty

        /** Every program the project builds, each a model `lean(…)` runs by its name. */
        @get:OutputDirectory
        abstract val programs: DirectoryProperty

        @get:OutputFile
        abstract val stamp: RegularFileProperty

        @TaskAction
        fun build() {
            val root = lakeProject.get().asFile
            val digest = MessageDigest.getInstance("SHA-256")
            sources.files.sortedBy { it.relativeTo(root).path }.forEach { source ->
                digest.update(source.relativeTo(root).path.toByteArray())
                digest.update(source.readBytes())
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            val built = stamp.get().asFile
            val any =
                programs
                    .get()
                    .asFile
                    .listFiles()
                    .orEmpty()
                    .isNotEmpty()
            if (any && built.exists() && built.readText() == hash) {
                logger.lifecycle("The Lean model is built from these sources already.")
                return
            }
            exec.exec {
                commandLine(lake(), "build")
                workingDir = root
            }
            built.writeText(hash)
        }

        /** Lake on the PATH, or where elan puts it. */
        private fun lake(): String {
            val path = System.getenv("PATH").orEmpty().split(File.pathSeparator)
            val elan = File(System.getProperty("user.home"), ".elan/bin").path
            return (path + elan).map { File(it, "lake") }.firstOrNull { it.canExecute() }?.path
                ?: throw GradleException(
                    "Lean's lake isn't on the PATH: install elan (https://lean-lang.org/install), " +
                        "which installs the Lean that models/lean/lean-toolchain names",
                )
        }
    }

// The Lake project where models go, if there is one: nothing names its programs.
val leanModels = layout.projectDirectory.dir("models/lean")
val lakefiles = listOf("lakefile.toml", "lakefile.lean")
if (lakefiles.any { leanModels.file(it).asFile.exists() }) {
    val leanModel by tasks.registering(LakeBuild::class) {
        description = "Checks the Lean proofs in models/lean and builds the models tests follow."
        group = "verification"
        lakeProject = leanModels
        sources.from(
            fileTree(leanModels) {
                include("**/*.lean", "lakefile.toml", "lean-toolchain", "lake-manifest.json")
                exclude(".lake/**")
            },
        )
        programs = leanModels.dir(".lake/build/bin")
        stamp = leanModels.file(".lake/build/sources.sha256")
    }
    docsTest.configure { dependsOn(leanModel) }
}

// Every module is published to Maven Central as io.proptastic:<module>, with the POM Central
// requires, its sources and its javadoc, as mutastic's are: each module applies the plugin and
// says what it is (a Java library, Kotlin, the Gradle plugin), and this is the rest. Signing uses
// an in-memory key from `signingInMemoryKey`, `signingInMemoryKeyId` and
// `signingInMemoryKeyPassword` (in the release workflow, secrets as ORG_GRADLE_PROJECT_
// variables); without one, as on a laptop or in CI, publications are left unsigned, and Central
// refuses them. A release is uploaded, then published once the `release` environment approves it
// (RELEASING.md): until then it can be dropped, and afterwards it never can.
//
// Each is published into a repository inside the build too, never ~/.m2
// (publishAllPublicationsToBuildRepository): the Maven plugin's tests build a project against it,
// and the release's dry run checks what a release would upload there.
allprojects {
    plugins.withId("com.vanniktech.maven.publish.base") {
        configure<PublishingExtension> {
            repositories {
                maven {
                    name = "build"
                    url = uri(rootProject.layout.buildDirectory.dir("repo"))
                }
            }
        }
        configure<com.vanniktech.maven.publish.MavenPublishBaseExtension> {
            publishToMavenCentral(automaticRelease = false)
            // Central counts every file of a release against a monthly limit, checksums and
            // signatures too, and requires only an MD5 and a SHA-1 beside each file and none beside
            // a signature (central.sonatype.org/publish/requirements), as mutastic's build says.
            checksums(
                com.vanniktech.maven.publish.Checksum.MD5,
                com.vanniktech.maven.publish.Checksum.SHA1,
            )
            excludeSignatureChecksums()
            if (providers.gradleProperty("signingInMemoryKey").isPresent) {
                signAllPublications()
            }
            pom {
                name = project.name
                description = provider { project.description }
                url = "https://docs.proptastic.io"
                inceptionYear = "2026"
                licenses {
                    license {
                        name = "Apache-2.0"
                        url = "https://www.apache.org/licenses/LICENSE-2.0"
                    }
                }
                developers {
                    developer {
                        id = "briancorbinxyz"
                        name = "Brian Corbin"
                        url = "https://github.com/briancorbinxyz"
                    }
                }
                scm {
                    url = "https://github.com/proptastic/proptastic"
                    connection = "scm:git:https://github.com/proptastic/proptastic.git"
                    developerConnection = "scm:git:ssh://git@github.com/proptastic/proptastic.git"
                }
            }
        }
        // Each module's javadoc jar held as the library's is (above): every warning fails it, but
        // doclint's "missing" group, which checkDocComments stands in for, and without the web fonts.
        tasks.withType<Javadoc>().configureEach {
            (options as StandardJavadocDocletOptions).apply {
                addBooleanOption("Xdoclint:all,-missing", true)
                addBooleanOption("Xwerror", true)
                addBooleanOption("quiet", true)
                addBooleanOption("-no-fonts", true)
                addFileOption("-add-stylesheet", javadocFonts)
            }
            inputs.file(javadocFonts)
        }
    }
}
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

// What a release uploads to Central, counted as Central counts it: each file a publication has (its
// jars, POM and Gradle module metadata), with its signature, MD5 and SHA-1. Central's free limit is
// a thousand files a month, and a release that fits four times leaves room for a fix after a
// release, as mutastic's limit does. A new module adds to it, so it's held here rather than found
// at upload.
val centralFilesPerRelease = 250
val checkCentralFiles by tasks.registering {
    description = "Fails when a release would upload more than $centralFilesPerRelease files to Maven Central."
    notCompatibleWithConfigurationCache("reads every module's publications")
    doLast {
        val files =
            allprojects.sumOf { module ->
                module.extensions
                    .findByType<PublishingExtension>()
                    ?.publications
                    ?.withType<MavenPublication>()
                    ?.sumOf { publication -> filesOf(module, publication) } ?: 0
            }
        logger.lifecycle("A release uploads $files files to Maven Central.")
        if (files > centralFilesPerRelease) {
            throw GradleException(
                "A release would upload $files files to Maven Central, over $centralFilesPerRelease: " +
                    "Central's monthly limit then fits fewer than four releases (RELEASING.md)",
            )
        }
    }
}

// A publication's files, each with its signature, MD5 and SHA-1: its artifacts, its POM, and its
// Gradle module metadata when it has one (a plugin marker has none).
fun filesOf(
    module: Project,
    publication: MavenPublication,
): Int {
    val metadata = "generateMetadataFileFor${publication.name.replaceFirstChar { it.uppercase() }}Publication"
    // A marker's task exists but writes nothing: it has no component, and so no artifacts.
    val hasMetadata = module.tasks.findByName(metadata)?.enabled == true && publication.artifacts.isNotEmpty()
    return 4 * (publication.artifacts.size + 1 + if (hasMetadata) 1 else 0)
}
tasks.check { dependsOn(checkCentralFiles) }
