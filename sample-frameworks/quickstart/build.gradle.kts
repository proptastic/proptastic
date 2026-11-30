// snippet: quickstart-gradle
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    java
}

repositories {
    // Until proptastic is on Maven Central: `just install` puts it here.
    mavenLocal()
    mavenCentral()
}

dependencies {
    testImplementation("io.proptastic:proptastic:0.1.0")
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

// For the Quickstart's AssertJ tabs: JUnit's assertions alone don't need it.
dependencies {
    // snippet: quickstart-gradle-assertj
    testImplementation("org.assertj:assertj-core:3.27.3")
    // end snippet
}
