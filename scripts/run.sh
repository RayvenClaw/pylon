#!/bin/sh
# Runs something in the toolchain image with this repository in it, e.g.
#   sh scripts/run.sh ./gradlew test
# With PYLON_LAB=1 the container can reach the test nodes of scripts/lab.
# The image is built the first time. Nothing has to be installed but docker.
set -eu
cd "$(dirname "$0")/.."
docker image inspect pylon-dev >/dev/null 2>&1 || docker build -t pylon-dev docker
exec docker run --rm --init --cpus "${CPUS:-5}" --cpu-shares 256 -v "$PWD:/src" -v pylon-gradle:/gradle -v pylon-m2:/root/.m2 \
	${PYLON_KEYSTORE:+-v "$PYLON_KEYSTORE:/key.p12:ro" -e PYLON_KEYSTORE=/key.p12 -e PYLON_KEYSTORE_PASSWORD} \
	${PYLON_LAB:+--network host -e PYLON_LAB} \
	pylon-dev "$@"
