// snippet: gradle-spock-plugins
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    groovy
}
// end snippet

repositories {
    // `just frameworks` installs the jar built from this clone here, ahead of Maven Central's,
    // so the docs show what the code beside them prints. Your own build needs only Central.
    mavenLocal()
    mavenCentral()
}

// snippet: gradle-spock-dependencies
dependencies {
    testImplementation("io.proptastic:proptastic:1.1.0")
    testImplementation("org.spockframework:spock-core:2.3-groovy-4.0")
    testImplementation("org.apache.groovy:groovy:4.0.28")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.2")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        exceptionFormat = TestExceptionFormat.FULL
        showStackTraces = false
    }
}
// end snippet
