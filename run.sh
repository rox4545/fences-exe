#!/bin/sh
cd "$(dirname "$0")" || exit 1
javac -encoding UTF-8 -d out src/*.java || exit 1
echo "Open http://localhost:8080"
java -cp out Server
