#!/bin/sh
# Runs inside the lab container: writes the cloud-init discs.
set -eu
cd /lab
[ -f id ] || ssh-keygen -q -t ed25519 -N '' -f id
for n in 1 2; do
	d=seed$n; mkdir -p $d
	printf 'instance-id: pve%s\nlocal-hostname: pve%s\n' $n $n >$d/meta-data
	cat >$d/user-data <<EOF
#cloud-config
disable_root: false
ssh_pwauth: true
manage_etc_hosts: false
chpasswd: { expire: false, users: [ { name: root, password: pylon-lab, type: text } ] }
users: [ { name: root, ssh_authorized_keys: [ "$(cat id.pub)" ] } ]
EOF
	cat >$d/network-config <<EOF
version: 2
ethernets:
  out: { match: { macaddress: "52:54:00:00:0$n:01" }, set-name: eth0, dhcp4: true }
  lan: { match: { macaddress: "52:54:00:00:0$n:02" }, set-name: eth1, addresses: [ 10.10.0.$n/24 ] }
EOF
	genisoimage -quiet -output seed$n.iso -volid cidata -joliet -rock $d/user-data $d/meta-data $d/network-config
done
