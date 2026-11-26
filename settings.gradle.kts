plugins {
    // Lets Gradle download the JDKs: 25 to compile, for the checks inside the compiler, and 17,
    // the oldest JDK proptastic supports, to run the tests.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "proptastic"
