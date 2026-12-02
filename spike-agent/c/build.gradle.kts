// SPIKE, not for merging: option C, proptastic's own pure-Java agent. Build the library first,
// `../../gradlew -p ../.. jar`. `./gradlew test` runs the races without the agent (1.0 as built),
// `./gradlew agentTest` with it; each writes build/races-<task>.txt.
plugins {
    java
}

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

val agent by sourceSets.creating

val agentJar by tasks.registering(Jar::class) {
    from(agent.output)
    archiveFileName = "proptastic-agent.jar"
    destinationDirectory = layout.buildDirectory.dir("agent")
    manifest { attributes("Premain-Class" to "io.proptastic.spike.agent.Agent") }
}

dependencies {
    testImplementation(files("../../build/libs/proptastic-0.1.0.jar"))
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    outputs.upToDateWhen { false }
    systemProperty("races.out", layout.buildDirectory.file("races-test.txt").get().asFile.path)
    doFirst { layout.buildDirectory.file("races-test.txt").get().asFile.delete() }
}

val agentTest by tasks.registering(Test::class) {
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform()
    dependsOn(agentJar)
    outputs.upToDateWhen { false }
    val jar = agentJar.get().archiveFile.get().asFile.path
    jvmArgs("-javaagent:$jar=com/example/races/")
    systemProperty("races.out", layout.buildDirectory.file("races-agentTest.txt").get().asFile.path)
    doFirst { layout.buildDirectory.file("races-agentTest.txt").get().asFile.delete() }
}
