// snippet: quickstart-gradle-head
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    java
}
// end snippet

// `just frameworks` installs the jar built from this clone here, ahead of Maven Central's, so the
// Quickstart shows what the code beside it prints. Your own build needs only Central, below.
repositories {
    mavenLocal()
}

// snippet: quickstart-gradle
repositories {
    mavenCentral()
}

dependencies {
    testImplementation("io.proptastic:proptastic:1.0.0")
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
