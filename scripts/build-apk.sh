#!/bin/sh
# Builds the signed APK for phones, and looks at what came out.
#
#   KEY=~/pylon-key sh scripts/build-apk.sh 1.0.0 [OUT.apk]
set -eu
version=${1:?usage: build-apk.sh VERSION [OUT.apk]}
cd "$(dirname "$0")/.."
out=${2:-pylon-v$version.apk}
key=${KEY:?the directory scripts/new-signing-key.sh has made}
PYLON_KEYSTORE=$(cd "$key" && pwd)/pylon.p12
PYLON_KEYSTORE_PASSWORD=$(cat "$key/password")
export PYLON_KEYSTORE PYLON_KEYSTORE_PASSWORD
sh scripts/run.sh ./gradlew --no-daemon --console=plain -q ":app:assembleRelease" "-PappVersion=$version"
cp app/build/outputs/apk/release/app-release.apk "$out"
sh scripts/run.sh sh scripts/verify-apk.sh "$out"
echo "$out: pylon $version, $(du -h "$out" | cut -f1)" >&2
