#!/bin/sh
# After data.sh: guest 101 on the first node, a small Alpine machine with the QEMU guest agent in it. For InsideTest.
# All of its system is the memory disk that QEMU is handed with the kernel: a real boot takes ten minutes in an emulator.
#   sh scripts/lab/agent.sh
set -eu
cd "$(dirname "$0")"
sh lab.sh ssh 1 'set -e
d=/var/lib/agent; r=$d/root
if ! test -f $d/done; then
	rm -rf $d; mkdir -p $r
	tar xf "$(ls /var/lib/vz/template/cache/alpine* | head -1)" -C $r
	cp /etc/resolv.conf $r/etc/
	mount -t proc proc $r/proc; trap "umount $r/proc 2>/dev/null || true" EXIT
	chroot $r /sbin/apk add -q --no-progress linux-virt qemu-guest-agent
	umount $r/proc; trap - EXIT
	cp $r/boot/vmlinuz-virt $d/
	m=$(ls $r/lib/modules); cd $r/lib/modules/$m
	# only the modules it needs, and those that they need
	for k in virtio_pci virtio_console virtio_blk ext4; do chroot $r /sbin/modprobe -S $m --show-depends $k 2>/dev/null || chroot $r /sbin/modprobe -S $m -D $k; done | sed -n "s/^insmod \([^ ]*\).*/\1/p" | awk "!seen[\$0]++" >$d/modules
	mkdir -p $r/mod; i=10; for f in $(cat $d/modules); do cp $r/$f $r/mod/$i-$(basename $f); i=$((i+1)); done
	rm -rf $r/lib/modules $r/boot $r/var/cache/apk; echo inside >$r/etc/hostname
	cat >$r/init <<"I"
#!/bin/sh
export PATH=/usr/sbin:/usr/bin:/sbin:/bin
mount -t proc proc /proc; mount -t sysfs sys /sys; mount -t devtmpfs dev /dev
hostname inside; for m in /mod/*; do insmod $m; done
mkdir -p /data /run; mount -t ext4 /dev/vda /data
until ls /dev/vport*p1; do sleep 1; done
echo "inside is up"
while true; do qemu-ga -m virtio-serial -p $(ls /dev/vport*p1); sleep 2; done
I
	chmod +x $r/init; cd $r; find . | cpio -o -H newc --quiet | gzip -1 >$d/initrd; cd /
	truncate -s 64M $d/disk.raw; mkfs.ext4 -qF $d/disk.raw; rm -rf $r; touch $d/done
fi
if ! qm status 101 >/dev/null 2>&1; then
	qm create 101 --name inside --kvm 0 --memory 384 --cores 1 --agent 1 --serial0 socket --ostype l26 --net0 virtio,bridge=vmbr0 \
		--args "-kernel $d/vmlinuz-virt -initrd $d/initrd -append \"console=ttyS0 quiet mitigations=off tsc=unstable\""
	qm importdisk 101 $d/disk.raw local --format qcow2 >/dev/null
	qm set 101 --virtio0 local:101/vm-101-disk-0.qcow2 >/dev/null
fi
qm status 101 | grep -q running || qm start 101
for i in $(seq 60); do qm agent 101 ping >/dev/null 2>&1 && break; sleep 4; done
qm agent 101 get-osinfo | grep pretty'
echo "lab agent: done"
