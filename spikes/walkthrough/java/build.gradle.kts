// The walkthrough's code: the desk TLA+ chose, checked by proptastic properties against the TLA+
// spec and the Lean model, for mutastic to judge. Build the library first: `../../../gradlew -p
// ../../.. jar`, and the Lean model: `lake build` in ../lean.
plugins {
    java
}

repositories {
    mavenCentral()
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 17
}

dependencies {
    testImplementation(files("../../../build/libs/proptastic-0.1.0.jar"))
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    systemProperty("walkthrough.dir", file("..").path)
    testLogging { showStandardStreams = true }
}
