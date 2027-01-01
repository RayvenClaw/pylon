#!/bin/sh
# Two throwaway Proxmox VE nodes (QEMU without KVM, so slow) for trying the app against the real API.
#   sh scripts/lab/lab.sh up|provision|ssh N [CMD]|down
# Node 1: https://127.0.0.1:8106   Node 2: https://127.0.0.1:8206, Backup Server on 8207.   root / pylon-lab
set -eu
here=$(cd "$(dirname "$0")" && pwd)
lab=${LAB:-/var/tmp/proxapp/lab}
in_lab() { docker exec -i pylon-lab "$@"; }
node() { n=$1; shift; in_lab ssh -i /lab/id -p 22${n}0 -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o LogLevel=ERROR root@127.0.0.1 "$@"; }
case ${1:?up, provision, ssh or down} in
up)
	mkdir -p "$lab"
	docker image inspect pylon-lab >/dev/null 2>&1 || docker build -q -t pylon-lab "$here"
	[ -f "$lab/base.qcow2" ] || { curl -fL --retry 3 -o "$lab/base.part" https://cloud.debian.org/images/cloud/trixie/latest/debian-13-genericcloud-amd64.qcow2; mv "$lab/base.part" "$lab/base.qcow2"; }
	docker run --rm -v "$lab:/lab" -v "$here:/scripts:ro" pylon-lab sh /scripts/seed.sh
	docker run -d --name pylon-lab --init --cpu-shares 256 -v "$lab:/lab" -v "$here:/scripts:ro" \
		-p 127.0.0.1:8106:8106 -p 127.0.0.1:8206:8206 -p 127.0.0.1:8207:8207 pylon-lab sh /scripts/vm.sh ;;
provision)
	for n in 1 2; do
		( until node $n true 2>/dev/null; do sleep 10; done
		  node $n 'cloud-init status --wait >/dev/null || true; cat >/root/provision.sh' <"$here/provision.sh"
		  node $n "sh /root/provision.sh $n" >"$lab/provision$n.log" 2>&1 && echo "pve$n done" || echo "pve$n FAILED, see $lab/provision$n.log" ) &
	done
	wait ;;
ssh) n=$2; shift 2; node $n "$@" ;;
down) docker rm -f pylon-lab ;;
esac
