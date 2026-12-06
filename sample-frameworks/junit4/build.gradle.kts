// snippet: gradle-junit4-plugins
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

// snippet: gradle-junit4-dependencies
dependencies {
    testImplementation("io.proptastic:proptastic:1.0.0")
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
