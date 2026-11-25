// proptastic's fluent spike, Java edition: forAll(…).example(…).check(…) inside plain @Test methods.
// The library needs only opentest4j, for its failure type; the tests use JUnit Jupiter and AssertJ.
plugins {
    `java-library`
}

group = "io.proptastic"
version = "0.1.0"

repositories {
    mavenCentral()
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 17
}

dependencies {
    api("org.opentest4j:opentest4j:1.3.0")

    testImplementation("org.assertj:assertj-core:3.27.3")
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.junit.jupiter:junit-jupiter-params")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

fun Test.proptasticProperties() {
    systemProperties(System.getProperties().filterKeys { (it as String).startsWith("proptastic.") }.mapKeys { it.key as String })
}

tasks.test {
    useJUnitPlatform { excludeTags("failing") }
    systemProperty("proptastic.dir", layout.buildDirectory.dir("proptastic-test").get().asFile.path)
    proptasticProperties()
    testLogging { showStandardStreams = true }
}

// The two showcase properties that fail on purpose, to show shrinking and the pin line: `./gradlew failing`.
tasks.register<Test>("failing") {
    description = "Runs the showcase properties that fail on purpose."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("failing") }
    ignoreFailures = true
    outputs.upToDateWhen { false }
    systemProperty("proptastic.replay", "false")
    proptasticProperties()
    testLogging {
        events("passed", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStackTraces = false
        showCauses = true
    }
}
