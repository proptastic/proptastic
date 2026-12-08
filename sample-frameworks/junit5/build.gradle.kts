// snippet: gradle-junit5-plugins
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

// snippet: gradle-junit5-dependencies
dependencies {
    testImplementation("io.proptastic:proptastic:1.1.0")
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        exceptionFormat = TestExceptionFormat.FULL
        showStackTraces = false
    }
}
// end snippet
