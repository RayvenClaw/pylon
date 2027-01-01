#!/bin/sh
# Stands in for Unraid, which cannot be set up without a USB stick and a licence: something that answers with the schema of its
# API, one of a new version on port 9443 and one of an old version on 9444. The key is "test-key".
#   sh scripts/lab/unraid.sh up|down|log
# The schemas (GPL-2.0-or-later) are downloaded from github.com/unraid/api, and are not part of this repository.
set -eu
cd "$(dirname "$0")/unraid"
NEW=v4.37.19
OLD=v4.22.2

case "${1:-}" in
up)
	docker rm -f pylon-unraid >/dev/null 2>&1 || true
	for v in $NEW $OLD; do
		curl -fsSL --retry 3 "https://raw.githubusercontent.com/unraid/api/$v/api/generated-schema.graphql" | docker run --rm -i -v pylon-unraid:/lab node:24 sh -c "cat > /lab/$v.graphql"
	done
	docker run -d --name pylon-unraid --init --network host -v pylon-unraid:/lab -v "$PWD/server.js:/lab/server.js:ro" \
		${HTTPS_PROXY:+-e HTTPS_PROXY} ${NODE_EXTRA_CA_CERTS:+-e NODE_EXTRA_CA_CERTS=/ca.pem -v "$NODE_EXTRA_CA_CERTS:/ca.pem:ro"} -w /lab node:24 sh -c "
		npm install --no-save --no-audit --no-fund graphql@16.11.0 graphql-ws@6.0.6 ws@8.18.3 &&
		openssl req -x509 -newkey rsa:2048 -nodes -keyout k.pem -out c.pem -days 3650 -subj /CN=tower.local 2>/dev/null &&
		{ node server.js $OLD.graphql 9444 /lab & exec node server.js $NEW.graphql 9443 /lab; }" >/dev/null
	for _ in $(seq 60); do
		[ "$(docker logs pylon-unraid 2>&1 | grep -c 'listens on')" = 2 ] && exit 0
		sleep 1
	done
	docker logs pylon-unraid
	exit 1
	;;
down) docker rm -f pylon-unraid && docker volume rm pylon-unraid ;;
log) docker logs pylon-unraid ;;
*)
	sed -n '2,5p' "$0"
	exit 1
	;;
esac
