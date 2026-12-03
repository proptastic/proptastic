plugins {
    // Lets Gradle download the JDKs: 25 to compile, for the checks inside the compiler, and 17,
    // the oldest JDK proptastic supports, to run the tests.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "proptastic"

// Kotlin's own ways into proptastic, as a jar of their own, so the library's needs no Kotlin.
include("proptastic-kotlin")
project(":proptastic-kotlin").projectDir = file("kotlin")
