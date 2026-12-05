// snippet: gradle-main-plugins
plugins {
    application
}
// end snippet

repositories {
    // Until proptastic is on Maven Central, `just frameworks` installs its jar here.
    mavenLocal()
    mavenCentral()
}

// snippet: gradle-main-dependencies
dependencies {
    implementation("io.proptastic:proptastic:1.0.0")
}

application {
    mainClass = "SortCheck"
}
// end snippet
