#!/usr/bin/env bash
# Reset CS307-DB and load defense_seed.sql only (35 rows in t, 3 in dept).
# Use this before interactive defense — NOT run_demo.sh (which mutates data).
set -euo pipefail

cd "$(dirname "$0")/.."
MVN="${MVN:-mvn}"
LAUNCH_CLI=false

for arg in "$@"; do
  case "$arg" in
    --cli) LAUNCH_CLI=true ;;
  esac
done

echo "Compiling project..."
"$MVN" -q -DskipTests compile

CLASSPATH="target/classes:$("$MVN" -q -DincludeScope=runtime -Dmdep.outputFile=/dev/stdout dependency:build-classpath)"

echo "Resetting CS307-DB and loading defense seed..."
java -cp "$CLASSPATH" edu.sustech.cs307.DemoRunner demo/defense_seed.sql --quiet

echo ""
echo "Defense baseline ready:"
echo "  show tables;     -> t, dept"
echo "  select count(*) from t where t.age >= 18 and t.gpa >= 3.0;  -> 31"
echo "  select max(t.age) from t;  -> 21"
echo ""
if $LAUNCH_CLI; then
  echo "Starting interactive DBEntry..."
  exec java -cp "$CLASSPATH" edu.sustech.cs307.DBEntry
else
  echo "Start interactive CLI:"
  echo "  mvn -q compile exec:java"
  echo ""
  echo "Mid-demo reset inside CLI: type  reset"
fi
