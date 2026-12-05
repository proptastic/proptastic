plugins {
    // Lets Gradle download the JDKs: 25 to compile, for the checks inside the compiler, and 17,
    // the oldest JDK proptastic supports, to run the tests.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "proptastic"

// Kotlin's own ways into proptastic, as a jar of their own, so the library's needs no Kotlin.
include("proptastic-kotlin")
project(":proptastic-kotlin").projectDir = file("kotlin")

// The optional agent: switch points for .threads(n) in code that isn't written for them, a jar of
// its own as it needs JDK 24 or later in the test JVM (decision 65).
include("proptastic-agent")
project(":proptastic-agent").projectDir = file("agent")

// Fuzz's worker: a JVM on the project's test class path that searches its properties for the CLI,
// over a line protocol (decision 70).
include("proptastic-fuzz")
project(":proptastic-fuzz").projectDir = file("fuzz")

// The internet module: IP addresses, host names, emails and URLs, provisional words in a jar of
// their own, as their profiles are contested (decision 94).
include("proptastic-internet")
project(":proptastic-internet").projectDir = file("internet")

// The CLI's commands in Java, which the Gradle and Maven plugins run, so a Java project needs no
// native CLI (decision 102).
include("proptastic-commands")
project(":proptastic-commands").projectDir = file("commands")

// The Gradle plugin, `io.proptastic`: the commands as tasks, and the settings on every test task
// (decision 102).
include("proptastic-gradle-plugin")
project(":proptastic-gradle-plugin").projectDir = file("gradle-plugin")

// The Maven plugin, `io.proptastic:proptastic-maven-plugin`: the commands as goals, and the settings
// on Surefire and Failsafe as a lifecycle extension (decision 102).
include("proptastic-maven-plugin")
project(":proptastic-maven-plugin").projectDir = file("maven-plugin")
