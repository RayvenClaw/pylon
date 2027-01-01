#!/bin/sh
# Runs inside the lab container: boots both nodes. Node N gets ssh 22N0 and web 80N6 / 80N7.
set -eu
cd /lab
for n in 1 2; do
	[ -f pve$n.qcow2 ] || qemu-img create -q -f qcow2 -b base.qcow2 -F qcow2 pve$n.qcow2 32G
	if [ $n = 1 ]; then link=listen=127.0.0.1:12345; else link=connect=127.0.0.1:12345; fi
	qemu-system-x86_64 -name pve$n -machine q35 -accel tcg,thread=multi,tb-size=512 -cpu max -smp 3 -m 3072 -display none \
		-drive file=pve$n.qcow2,if=virtio,cache=unsafe,discard=unmap -drive file=seed$n.iso,if=virtio,format=raw,readonly=on \
		-netdev user,id=out,hostfwd=tcp::22${n}0-:22,hostfwd=tcp::8${n}06-:8006,hostfwd=tcp::8${n}07-:8007 \
		-device virtio-net-pci,netdev=out,mac=52:54:00:00:0$n:01 \
		-netdev socket,id=lan,$link -device virtio-net-pci,netdev=lan,mac=52:54:00:00:0$n:02 \
		-device qemu-xhci -device usb-tablet -serial file:pve$n.console -daemonize -pidfile pve$n.pid
	sleep 2
done
exec sleep infinity
