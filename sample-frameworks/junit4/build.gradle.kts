// snippet: gradle-junit4-plugins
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

// snippet: gradle-junit4-dependencies
dependencies {
    testImplementation("io.proptastic:proptastic:0.1.0")
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    useJUnit()
    testLogging {
        exceptionFormat = TestExceptionFormat.FULL
        showStackTraces = false
    }
}
// end snippet
