#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
MVN="${MVN:-/opt/homebrew/bin/mvn}"

echo "Compiling project..."
"$MVN" -q compile

echo "Running presentation demo (fresh database)..."
"$MVN" -q exec:java \
  -Dexec.mainClass=edu.sustech.cs307.DemoRunner \
  -Dexec.args="demo/presentation.sql"
