#!/bin/sh
# Builds the models and the bench, then runs every measurement into results/. One job at a time,
# so the numbers aren't fighting each other for cores. Needs: the proptastic jar (./gradlew jar),
# Lean 4.36.0 under elan, Rust 1.100.0, and Gradle's JDK 17.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
cd "$here"
java_home=${JAVA_HOME:-$HOME/.gradle/jdks/eclipse_adoptium-17-aarch64-os_x.2/jdk-17.0.20.1+1/Contents/Home}
gradle_cache=$HOME/.gradle/caches/modules-2/files-2.1
jspecify=$(find "$gradle_cache/org.jspecify/jspecify/1.0.1" -name jspecify-1.0.1.jar)
opentest4j=$(find "$gradle_cache/org.opentest4j/opentest4j/1.3.0" -name opentest4j-1.3.0.jar)
classpath=build/classes:../../build/libs/proptastic-0.1.0.jar:$jspecify:$opentest4j

(cd lean && PATH=$HOME/.elan/toolchains/leanprover--lean4---v4.36.0/bin:$PATH lake build)
(cd rust && "$HOME/.cargo/bin/cargo" build --release --offline -j 4)
mkdir -p build/classes results
"$java_home/bin/javac" -d build/classes -cp "$classpath" $(find java -name '*.java')
bench() { "$java_home/bin/java" -cp "$classpath" io.proptastic.protocol.Bench "$@"; }

lean=lean/.lake/build/bin/model-bench
rust=rust/target/release/model-bench
runs=${RUNS:-5}
calls=${CALLS:-10000}
rounds=${ROUNDS:-3}

# The model's side of a call, with no pipe: decode, answer, encode.
for payload in order trades; do bench requests $payload build/requests; done
: > results/model-side.txt
for model in $lean $rust; do
  for payload in order trades; do
    for format in json cbor proto sbe; do
      n=200000; [ $payload = trades ] && n=20000
      for round in 1 2 3 4 5; do
        printf '%s %s %s %s ' "$model" $payload $format $round >> results/model-side.txt
        $model $payload $format bench $n < build/requests/$payload.$format >> results/model-side.txt
      done
    done
  done
done
for payload in order trades; do
  for round in 1 2 3 4 5; do
    printf 'lean %s work %s ' $payload $round >> results/model-side.txt
    $lean $payload work bench 200000 < build/requests/$payload.json >> results/model-side.txt
  done
done

# proptastic's side of each codec, with no process.
for payload in order trades; do
  n=2000000; [ $payload = trades ] && n=20000
  bench codec $payload $n > results/codec-$payload.txt
done

# Whole calls over the pipe, interleaved; each round a fresh JVM and fresh model processes.
for round in $(seq "$rounds"); do
  for payload in order trades; do
    bench run $payload "$runs" "$calls" nofloor $lean > results/run-lean-$payload-$round.txt
    bench run $payload "$runs" "$calls" floor $rust > results/run-rust-$payload-$round.txt
  done
done

# A whole .follows run against a plain check: the share of a try that's the model at all.
bench property 5 10000 $lean > results/property-lean.txt
bench property 5 10000 $rust > results/property-rust.txt
