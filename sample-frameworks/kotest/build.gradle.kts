// snippet: gradle-kotest-plugins
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    kotlin("jvm") version "2.2.21"
}
// end snippet

repositories {
    // Until proptastic is on Maven Central, `just frameworks` installs its jar here.
    mavenLocal()
    mavenCentral()
}

// snippet: gradle-kotest-dependencies
dependencies {
    testImplementation("io.proptastic:proptastic:0.1.0")
    testImplementation("io.kotest:kotest-runner-junit5:5.9.1")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        exceptionFormat = TestExceptionFormat.FULL
        showStackTraces = false
    }
}
// end snippet
