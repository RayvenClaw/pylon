#!/bin/sh
# After provisioning: makes a cluster of the two nodes and puts something into it to look at.
#   sh scripts/lab/data.sh
set -eu
cd "$(dirname "$0")"
one() { sh lab.sh ssh 1 "$@"; }
two() { sh lab.sh ssh 2 "$@"; }
# let node 2 sign in to node 1, and have each listen on the private net
# pvecm uses the RSA key
two 'test -f /root/.ssh/id_rsa || ssh-keygen -q -t rsa -b 4096 -N "" -f /root/.ssh/id_rsa'
two 'cat /root/.ssh/id_rsa.pub' | one 'cat >>/etc/pve/priv/authorized_keys'
one 'test -f /etc/pve/corosync.conf || pvecm create pylab --link0 10.10.0.1'
sleep 10
two 'test -f /etc/pve/corosync.conf || pvecm add 10.10.0.1 --link0 10.10.0.2 --use_ssh 1'
sleep 20
one 'pvecm status | grep -E "Quorate|Nodes:"'
for n in one two; do
	$n 'mkdir -p /run/network; ip link show vmbr0 >/dev/null 2>&1 || { printf "\nauto vmbr0\niface vmbr0 inet manual\n\tbridge-ports none\n\tbridge-stp off\n\tbridge-fd 0\n" >>/etc/network/interfaces; ifup vmbr0 || ifreload -a; }'
done
one 'pveam update >/dev/null; t=$(pveam available --section system | awk "/alpine.*amd64/ {print \$2}" | tail -1); test -f /var/lib/vz/template/cache/$t || pveam download local $t'
one 'pct status 200 >/dev/null 2>&1 || pct create 200 local:vztmpl/$(ls /var/lib/vz/template/cache | head -1) --hostname web01 --rootfs local:1 --memory 128 --cores 1 --password pylon-lab --net0 name=eth0,bridge=vmbr0,ip=10.20.0.5/24 --unprivileged 1 --tags "prod;web" --description "The test container" && pct start 200'
one 'qm status 100 >/dev/null 2>&1 || qm create 100 --name db01 --kvm 0 --memory 256 --cores 1 --net0 virtio,bridge=vmbr0 --scsihw virtio-scsi-single --scsi0 local:1,format=qcow2 --serial0 socket --ostype l26 --tags prod && qm start 100'
two 'proxmox-backup-manager datastore list | grep -q backups || proxmox-backup-manager datastore create backups /var/lib/pbs-backups'
fingerprint=$(two "proxmox-backup-manager cert info | sed -n 's/^Fingerprint (sha256): //p'")
one "pvesm status | grep -q ^pbs || pvesm add pbs pbs --server 10.10.0.2 --datastore backups --username root@pam --password pylon-lab --fingerprint $fingerprint"
one 'vzdump 200 --storage pbs --mode stop --notes-template "{{guestname}}" >/dev/null && echo backed up'
one 'pvesh get /cluster/backup --output-format json | grep -q schedule || pvesh create /cluster/backup --schedule 21:00 --storage pbs --all 1 --comment Nightly'
one 'pvesh get /cluster/firewall/rules --output-format json | grep -q comment || pvesh create /cluster/firewall/rules --type in --action ACCEPT --proto tcp --dport 8006 --comment "web interface" --enable 1'
echo "lab data: done"
