#!/usr/bin/env bash
# Local verification without a Gradle daemon (this sandbox cannot keep a
# Gradle daemon alive: the client loses the daemon registry mid-handshake).
# The Gradle build files remain the canonical build for Android Studio / CI.
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME=${JAVA_HOME:-/home/hatch/build-tools-env/jdk21}
KOTLINC=/home/hatch/build-tools-env/kotlinc-dist/kotlinc/bin/kotlinc
LIBS=$(echo tools/libs/*.jar | tr ' ' ':')
SER_PLUGIN=/home/hatch/build-tools-env/kotlinc-dist/kotlinc/lib/kotlinx-serialization-compiler-plugin.jar
mkdir -p build/local/classes build/local/test-classes
echo "== compile main =="
find backend/src/main/kotlin -name '*.kt' > build/local/main-sources.txt
"$KOTLINC" @build/local/main-sources.txt -cp "$LIBS" -Xplugin="$SER_PLUGIN" -d build/local/classes > build/local/main-compile.log 2>&1 || { grep -v '^warning:' build/local/main-compile.log; echo "MAIN COMPILE FAILED"; exit 1; }
grep -v '^warning:' build/local/main-compile.log || true
cp backend/src/main/resources/sources.json build/local/classes/
echo "== compile tests =="
find backend/src/test/kotlin -name '*.kt' > build/local/test-sources.txt
"$KOTLINC" @build/local/test-sources.txt -cp "build/local/classes:$LIBS" -Xplugin="$SER_PLUGIN" -d build/local/test-classes > build/local/test-compile.log 2>&1 || { grep -v '^warning:' build/local/test-compile.log; echo "TEST COMPILE FAILED"; exit 1; }
grep -v '^warning:' build/local/test-compile.log || true
echo "== run tests =="
"$JAVA_HOME/bin/java" -jar tools/libs/junit-platform-console-standalone-1.11.4.jar execute \
  --class-path "build/local/classes:build/local/test-classes:$LIBS:/home/hatch/build-tools-env/kotlinc-dist/kotlinc/lib/kotlin-stdlib.jar" \
  --select-package com.ahmed.mangareader --details=summary --fail-if-no-tests
