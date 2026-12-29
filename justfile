# The build's verbs, one word each, the same as mutastic's where both have them: `just` lists
# them. A recipe is one line over Gradle or a script, so the words outlive the tool beneath.

set minimum-version := "1.59.0"
set default-list
# A recipe's arguments reach its commands as "$@", each as it was typed: a glob or a space in one
# isn't split or expanded again.
set positional-arguments

# Windows runs recipes in Git Bash's sh, which looks for a bare name on the PATH, not here: so
# the wrapper is named with ./ there too.
gradle := if os_family() == "windows" { "./gradlew.bat" } else { "./gradlew" }

# Turns on the repo's hooks and installs the docs site's packages, and the Chromium its build
# prints the cheatsheet's PDF with
[group('setup')]
setup:
    git config core.hooksPath .githooks
    # git blame reads .git-blame-ignore-revs only when told to, and fails when
    # the file is named but missing; set it where the file exists.
    if [ -f .git-blame-ignore-revs ]; then git config blame.ignoreRevsFile .git-blame-ignore-revs; fi
    npm ci --prefix docs
    cd docs && npx playwright install --only-shell chromium

# Says what this repository is, how to try it and where things are
[group('setup')]
start-here:
    @cat .github/start-here.txt

# Times the library's run of a property, scenario by scenario, or those the arguments pick:
# just bench list --slow
[group('run')]
bench *args:
    {{ gradle }} --quiet bench --args="$*"

# Compiles and packages the library, without the checks
[group('build')]
build:
    {{ gradle }} assemble

# Builds the jar and installs it in your local Maven repository, where a Gradle or Maven build
# finds it until proptastic is on Maven Central
[group('build')]
install:
    sh scripts/install.sh

# Writes gradle.lockfile again, after changing a version
[group('build')]
lock:
    {{ gradle }} lockDependencies --write-locks

# Formats the code
[group('check')]
fmt:
    {{ gradle }} spotlessApply

# Checks the format, Error Prone, NullAway, Checkstyle and the javadoc, without the tests
[group('check')]
lint:
    {{ gradle }} check -x test -x integrationTest -x jacocoTestReport -x jacocoTestCoverageVerification

# Runs the unit tier, or the tests the arguments pick: just test --tests '*OutputTest'
[group('check')]
test *args:
    {{ gradle }} test "$@"

# Runs the integration tier, the tests that start a process, use the network or wait on the
# clock: just integration --tests '*ThreadsTest'
[group('check')]
integration *args:
    {{ gradle }} integrationTest "$@"

# Everything a pull request needs to pass: the checks, the tests and the coverage floor
[group('check')]
check:
    {{ gradle }} build

# Checks every edition's adoption, the conformance scenarios and the docs' requirements in the
# contract, the Java edition's docs against them (docs-check, which reads the tags), and the
# checks' own tests; `just contract release rust 1.1.0` says what stops that release
[group('check')]
[script('sh')]
contract *args:
    set -eu
    [ "$#" -gt 0 ] || set -- check
    node --test --test-reporter=dot scripts/contract.test.mjs scripts/docs-check.test.mjs scripts/docs-lag.test.mjs
    node scripts/contract.mjs "$@"
    if [ "$1" = check ]; then node scripts/docs-check.mjs java; fi

# What CI runs on a pull request
[group('check')]
ci:
    {{ gradle }} build

# Runs the Maven sample's properties through Surefire and Failsafe, against the library's jar,
# then the one test a printed rerun line selects, and Failsafe's printed line with a unit test
# failing
[group('check')]
[script('bash')]
maven:
    set -euo pipefail
    {{ gradle }} -q jar
    version=$({{ gradle }} -q properties --property version | awk '/^version:/ { print $2 }')
    cd sample-maven
    ./mvnw -B -q install:install-file -Dfile="../build/libs/proptastic-$version.jar" \
      -DgroupId=io.proptastic -DartifactId=proptastic -Dversion="$version" -Dpackaging=jar
    ./mvnw -B test -Dproptastic.version="$version"
    rm -rf target/surefire-reports
    ./mvnw -B -q test -Dproptastic.version="$version" -Dtest='ListsProperties#reversesTwice'
    ran=$(grep -ho 'tests="[0-9]*"' target/surefire-reports/TEST-*.xml | tr -dc '0-9\n' | awk '{ n += $1 } END { print n }')
    if [ "$ran" != 1 ]; then
      echo "-Dtest='ListsProperties#reversesTwice' ran $ran tests, not the one it names" >&2
      exit 1
    fi
    # Failsafe's rerun line, with a unit test failing: it runs the property, and no unit test.
    export SAMPLE_FAILSAFE=1
    ./mvnw -B -q verify -Dproptastic.version="$version"
    rerun=$(sed 's/^rerun: //' target/failsafe-rerun.txt)
    rm -rf target/surefire-reports target/failsafe-reports
    SAMPLE_UNIT_FAILS=1 sh -c "$rerun -B -q -Dproptastic.version=$version"
    ran=$(grep -ho 'tests="[0-9]*"' target/failsafe-reports/TEST-*.xml | tr -dc '0-9\n' | awk '{ n += $1 } END { print n }')
    if [ "$ran" != 1 ] || ls target/surefire-reports/TEST-*.xml >/dev/null 2>&1; then
      echo "$rerun ran $ran of Failsafe's tests, or a unit test, not only the one it names" >&2
      exit 1
    fi

# Writes the coverage report over the tests, in build/reports/jacoco/test/html
[group('check')]
coverage:
    {{ gradle }} test jacocoTestReport

# Runs the showcase properties that fail on purpose, to show shrinking and the pin line
[group('check')]
failing *args:
    {{ gradle }} failing "$@"

# Runs each test framework's example under Gradle and Maven, and writes what each printed for
# the docs; `just frameworks check` fails if any of it changed
[group('docs')]
frameworks *args:
    sh scripts/frameworks.sh "$@"

# Writes the files the generated docs pages render, such as the Settings page's table and the
# fuzzing page's searches, again from the code; read the diff
[group('docs')]
docs-output:
    {{ gradle }} docsTest :proptastic-agent:fuzzingSearches -Pdocs.write=true

# Serves the docs site at localhost:4321, reloading as you edit
[group('docs')]
[working-directory('docs')]
docs:
    npm run dev

# Builds the docs site into docs/dist, failing on a broken link
[group('docs')]
[working-directory('docs')]
docs-build:
    npm run build

# Prints the next release's changelog section, as it would read
[group('merge')]
changelog-preview *args:
    sh scripts/changelog.sh preview "$@"

# Checks the changelog's entries, and that only a release edits CHANGELOG.md
[group('merge')]
changelog-check *args:
    sh scripts/changelog.sh check "$@"

# Merges a pull request once its checks pass, through the merge queue if main has one: just merge 7 body.txt
[group('merge')]
merge N *body:
    sh .githooks/merge-pr "$@"

# The release, in RELEASING.md's order. Agents may run release-prepare and release-check;
# release is Brian's. [confirm] only asks: `--yes` skips it, so the `release` environment's
# approval in CI is what stands between a recipe and a published release.

# Makes the release commit on a branch release-VERSION, the version and the changelog: just release-prepare 0.9.0
[group('release')]
release-prepare VERSION:
    sh scripts/release-prepare.sh "$@"

# Checks what a release needs, all at once, building what it uploads into build/repo: just release-check 0.9.0
[group('release')]
release-check VERSION:
    sh scripts/release-check.sh "$@"

# Brian's: tags main's head vVERSION and pushes it, which stages the release for its one approval
[confirm("Tag main's head and push it? release.yml then uploads it to Central unpublished, and publishes it only once the release environment's reviewer approves")]
[group('release')]
[script('bash')]
release VERSION:
    set -euo pipefail
    [[ "$1" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "release: '$1' isn't a version, X.Y.Z" >&2; exit 2; }
    git fetch --quiet origin main
    head=$(git rev-parse FETCH_HEAD)
    declared=$(git show "$head:build.gradle.kts" | sed -n 's/^version = "\([^"]*\)"$/\1/p')
    [[ "$declared" == "$1" ]] || { echo "release: main's build is version $declared, not $1: merge the release commit first" >&2; exit 1; }
    git tag "v$1" "$head"
    git push origin "refs/tags/v$1"
    echo "Pushed v$1 at $head: approve its release run once its summary reads right (gh run watch)"

# Checks the justfile's format, that its verbs are those .github/just-verbs.txt lists, and that
# `just start-here` names only verbs and paths that are here
[group('ci')]
[script('bash')]
justfile-check:
    set -euo pipefail
    just="{{ just_executable() }}"
    "$just" --justfile justfile --fmt --check
    if ! "$just" --justfile justfile --summary | tr ' ' '\n' | diff -u .github/just-verbs.txt -; then
      echo "The verbs aren't those .github/just-verbs.txt lists (-), but the justfile's (+)." >&2
      echo "People and agents type them: keep a verb, or say it's gone in the list and the docs." >&2
      exit 1
    fi
    sh scripts/start-here-check.sh "$just"
