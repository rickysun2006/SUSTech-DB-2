#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
MVN="${MVN:-mvn}"

echo "Compiling project..."
"$MVN" -q -DskipTests compile

echo "Running presentation demo (fresh database)..."
# pom.xml 里 exec:java 默认 mainClass 是 DBEntry，-Dexec.mainClass 无法覆盖，
# 所以直接用 classpath 启动 DemoRunner。
CLASSPATH="target/classes:$("$MVN" -q -DincludeScope=runtime -Dmdep.outputFile=/dev/stdout dependency:build-classpath)"
java -cp "$CLASSPATH" edu.sustech.cs307.DemoRunner demo/presentation.sql
