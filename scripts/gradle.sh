#!/bin/sh
# Runs gradle in the build container, gently: other builds share this machine.
cd "$(dirname "$0")/.." && exec nice -n 19 sh scripts/run.sh ./gradlew --no-daemon --console=plain "$@"
