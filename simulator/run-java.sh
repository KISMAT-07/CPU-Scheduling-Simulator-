#!/bin/sh
set -e

OUTPUT_DIR="out/classes"

rm -rf out
mkdir -p "$OUTPUT_DIR"

javac --add-modules jdk.httpserver -d "$OUTPUT_DIR" $(find src/main/java -name "*.java")
cp -R src/main/resources/. "$OUTPUT_DIR"/

java --add-modules jdk.httpserver -cp "$OUTPUT_DIR" com.college.cpuscheduler.SchedulerApplication
