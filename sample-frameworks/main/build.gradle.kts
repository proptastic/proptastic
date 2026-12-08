// snippet: gradle-main-plugins
plugins {
    application
}
// end snippet

repositories {
    // `just frameworks` installs the jar built from this clone here, ahead of Maven Central's,
    // so the docs show what the code beside them prints. Your own build needs only Central.
    mavenLocal()
    mavenCentral()
}

// snippet: gradle-main-dependencies
dependencies {
    implementation("io.proptastic:proptastic:1.1.0")
}

application {
    mainClass = "SortCheck"
}
// end snippet
