#!/bin/sh
# Fetches the Maven each sample's wrapper pins into a Maven user home, trying again when the
# download fails. A wrapper fetches its Maven from Maven Central on its first run and tries once:
# CI's frameworks job failed three runs on 19 Dec 2026 at that one fetch ("wget: Failed to fetch
# .../apache-maven-3.9.11-bin.zip"). CI runs this before the builds that use the home, so a
# failure here is the network's, said as such, and never a test's.
#
#   scripts/fetch-maven.sh <maven-user-home>   as MAVEN_USER_HOME, which the builds are then given
set -eu
if [ "$#" -ne 1 ]; then
  sed -n '8s/^# *//p' "$0" >&2
  exit 2
fi
root=$(cd "$(dirname "$0")/.." && pwd)
MAVEN_USER_HOME=$1
export MAVEN_USER_HOME
tries=4

# The Maven the wrapper $1 pins, fetched in at most $tries tries, 15s apart and then longer.
fetch() {
  try=1
  # `-v` runs no build, so it reads nothing from Central but the distribution itself.
  until "$1" -B -v > /dev/null; do
    if [ "$try" -ge "$tries" ]; then
      echo "fetch-maven: Maven Central didn't serve $1's Maven in $tries tries" >&2
      exit 1
    fi
    echo "fetch-maven: try $try of $tries failed; trying again in $((15 * try))s" >&2
    sleep $((15 * try))
    try=$((try + 1))
  done
  echo "fetch-maven: $("$1" -B -v | head -n 1), $1's, is in $MAVEN_USER_HOME/wrapper"
}

for wrapper in sample-maven/mvnw sample-frameworks/mvnw; do
  fetch "$root/$wrapper"
done
