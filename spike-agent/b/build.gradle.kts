// SPIKE, not for merging: option B, Fray (Apache-2.0) as a black box, through its own Gradle
// plugin and JUnit extension. The races are option C's classes, compiled from ../c.
plugins {
    java
    id("org.pastalab.fray.gradle") version "0.9.3"
}

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

sourceSets {
    main {
        java.srcDir("../c/src/main/java")
    }
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
