#!/bin/sh
# Runs TLC on every design and question, and dumps the chosen design's state graph for the Java
# side. TLA2TOOLS is tla2tools.jar (tlaplus v1.7.4).
set -e
cd "$(dirname "$0")"
tlc() { java -XX:+UseParallelGC -cp "${TLA2TOOLS:?set TLA2TOOLS to tla2tools.jar}" tlc2.TLC -deadlock "$@" Trading; }
for config in check-then-execute lock reserve single-writer optimistic lock-crash reserve-capacity reserve-lease reserve-lease-live; do
  printf '%-22s ' "$config"
  tlc -config "$config.cfg" 2>&1 | grep -E 'is violated|were violated|No error has been found' | head -1
done
tlc -config follows.cfg -dump dot,actionlabels trading.dot | grep 'distinct states found'
