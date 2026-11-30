#!/bin/sh
# Builds the library's jar and installs it in the local Maven repository (~/.m2/repository), so a
# Gradle build with mavenLocal() or any Maven build resolves io.proptastic:proptastic as it will
# from Maven Central. Until proptastic is published, this is how a project gets it: `just install`.
#
# The jar goes in with the pom a published one would have, listing its one dependency, so the
# build that uses it sees the same dependencies as a reader's will.

set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"
./gradlew -q jar
version=$(./gradlew -q properties --property version | awk '/^version:/ { print $2 }')
opentest4j=$(awk -F'"' '/^opentest4j = "/ { print $2; exit }' gradle/libs.versions.toml)

pom=$(mktemp)
trap 'rm -f "$pom"' EXIT
cat > "$pom" << EOF
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>io.proptastic</groupId>
  <artifactId>proptastic</artifactId>
  <version>$version</version>
  <dependencies>
    <dependency>
      <groupId>org.opentest4j</groupId>
      <artifactId>opentest4j</artifactId>
      <version>$opentest4j</version>
    </dependency>
  </dependencies>
</project>
EOF
# The Maven wrapper beside the frameworks' builds, so this needs no Maven of its own.
cd sample-frameworks
./mvnw -B -q install:install-file -Dfile="$root/build/libs/proptastic-$version.jar" \
  -DpomFile="$pom"
echo "install: io.proptastic:proptastic:$version is in your local Maven repository"
