#!/bin/sh
# Runs all four algorithms under the same load and compares them.
# Usage: ./run-demo.sh [steady|burst|ramp-up|ramp-down] [seconds]
cd "$(dirname "$0")" && mvn -q compile exec:java -Dexec.args="demo ${1:-burst} ${2:-10}"
