// snippet: gradle-testng-plugins
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    java
}
// end snippet

repositories {
    // `just frameworks` installs the jar built from this clone here, ahead of Maven Central's,
    // so the docs show what the code beside them prints. Your own build needs only Central.
    mavenLocal()
    mavenCentral()
}

// snippet: gradle-testng-dependencies
dependencies {
    testImplementation("io.proptastic:proptastic:1.0.0")
    testImplementation("org.testng:testng:7.11.0")
}

tasks.test {
    useTestNG()
    testLogging {
        exceptionFormat = TestExceptionFormat.FULL
        showStackTraces = false
    }
}
// end snippet
