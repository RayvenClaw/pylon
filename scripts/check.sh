#!/bin/sh
# Everything that must be fine before a commit: the tests and Android's lint.
#   sh scripts/check.sh
set -eu
cd "$(dirname "$0")/.."
sh scripts/run.sh ./gradlew --no-daemon --console=plain :core:test :app:lintDebug :app:testDebugUnitTest "$@"
echo "pylon: OK" >&2
