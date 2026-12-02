#!/bin/sh
# Opens the JavaFX dashboard. Requires JDK 17+ and Maven on PATH.
cd "$(dirname "$0")" && mvn -q javafx:run
