// snippet: gradle-testng-plugins
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    java
}
// end snippet

repositories {
    // Until proptastic is on Maven Central, `just frameworks` installs its jar here.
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
