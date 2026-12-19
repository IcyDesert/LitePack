#!/bin/sh
set -eu
cd "$(dirname "$0")"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d "$out" \
  src/main/java/dev/litepack/plan/*.java src/test/java/dev/litepack/plan/*.java
java -ea -cp "$out" dev.litepack.plan.PlannerTest
