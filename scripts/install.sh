#!/bin/sh
# Builds the library's jar and installs it in the local Maven repository (~/.m2/repository), so a
# Gradle build with mavenLocal() or any Maven build resolves io.proptastic:proptastic as it will
# from Maven Central. Until proptastic is published, this is how a project gets it: `just install`.
#
#   scripts/install.sh               into ~/.m2/repository, yours
#   scripts/install.sh <repository>  into that directory instead, as scripts/frameworks.sh does,
#                                    so a build's own checks leave your ~/.m2 as it was
#
# The jar goes in with the pom a published one would have, listing its one dependency, so the
# build that uses it sees the same dependencies as a reader's will.

set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
# Maven's own -Dmaven.repo.local, given only when a repository is named.
repository=${1:+-Dmaven.repo.local=$1}
cd "$root"
./gradlew -q jar :proptastic-kotlin:jar :proptastic-agent:jar :proptastic-fuzz:jar \
  :proptastic-internet:jar
version=$(./gradlew -q properties --property version | awk '/^version:/ { print $2 }')
opentest4j=$(awk -F'"' '/^opentest4j = "/ { print $2; exit }' gradle/libs.versions.toml)
kotlin=$(awk -F'"' '/^kotlin = "/ { print $2; exit }' gradle/libs.versions.toml)

pom=$(mktemp)
kotlin_pom=$(mktemp)
agent_pom=$(mktemp)
fuzz_pom=$(mktemp)
internet_pom=$(mktemp)
trap 'rm -f "$pom" "$kotlin_pom" "$agent_pom" "$fuzz_pom" "$internet_pom"' EXIT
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
./mvnw -B -q $repository install:install-file -Dfile="$root/build/libs/proptastic-$version.jar" \
  -DpomFile="$pom"
echo "install: io.proptastic:proptastic:$version is in ${1:-your local Maven repository}"

# proptastic-kotlin: Kotlin's own ways in, a jar of its own, needing the library and Kotlin's
# standard library.
cat > "$kotlin_pom" << EOF
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>io.proptastic</groupId>
  <artifactId>proptastic-kotlin</artifactId>
  <version>$version</version>
  <dependencies>
    <dependency>
      <groupId>io.proptastic</groupId>
      <artifactId>proptastic</artifactId>
      <version>$version</version>
    </dependency>
    <dependency>
      <groupId>org.jetbrains.kotlin</groupId>
      <artifactId>kotlin-stdlib</artifactId>
      <version>$kotlin</version>
    </dependency>
  </dependencies>
</project>
EOF
./mvnw -B -q $repository install:install-file \
  -Dfile="$root/kotlin/build/libs/proptastic-kotlin-$version.jar" -DpomFile="$kotlin_pom"
echo "install: io.proptastic:proptastic-kotlin:$version is in ${1:-your local Maven repository}"

# proptastic-agent: switch points in plain code, for -javaagent on a JDK 24 or later test JVM. It
# needs nothing at run time but the library the rewritten code calls, which the tests have.
cat > "$agent_pom" << EOF
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>io.proptastic</groupId>
  <artifactId>proptastic-agent</artifactId>
  <version>$version</version>
</project>
EOF
./mvnw -B -q $repository install:install-file \
  -Dfile="$root/agent/build/libs/proptastic-agent-$version.jar" -DpomFile="$agent_pom"
echo "install: io.proptastic:proptastic-agent:$version is in ${1:-your local Maven repository}"

# proptastic-fuzz: fuzz's worker, which the CLI starts on the project's test class path. It needs
# nothing of its own at run time: the library and JUnit's Launcher are on that class path.
cat > "$fuzz_pom" << EOF
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>io.proptastic</groupId>
  <artifactId>proptastic-fuzz</artifactId>
  <version>$version</version>
</project>
EOF
./mvnw -B -q $repository install:install-file \
  -Dfile="$root/fuzz/build/libs/proptastic-fuzz-$version.jar" -DpomFile="$fuzz_pom"
echo "install: io.proptastic:proptastic-fuzz:$version is in ${1:-your local Maven repository}"

# proptastic-internet: the internet module's words, a jar of its own as they're provisional. It
# needs the library alone.
cat > "$internet_pom" << EOF
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>io.proptastic</groupId>
  <artifactId>proptastic-internet</artifactId>
  <version>$version</version>
  <dependencies>
    <dependency>
      <groupId>io.proptastic</groupId>
      <artifactId>proptastic</artifactId>
      <version>$version</version>
    </dependency>
  </dependencies>
</project>
EOF
./mvnw -B -q $repository install:install-file \
  -Dfile="$root/internet/build/libs/proptastic-internet-$version.jar" -DpomFile="$internet_pom"
echo "install: io.proptastic:proptastic-internet:$version is in ${1:-your local Maven repository}"
