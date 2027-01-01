#!/bin/sh
# Runs on a node (as root): installs Proxmox VE, without its kernel, and on node 2 the Backup Server.
set -eu
export DEBIAN_FRONTEND=noninteractive
n=$1
cat >/etc/hosts <<EOF
127.0.0.1 localhost
10.10.0.1 pve1.lab pve1
10.10.0.2 pve2.lab pve2
EOF
echo "root:pylon-lab" | chpasswd
curl -fsSL https://enterprise.proxmox.com/debian/proxmox-archive-keyring-trixie.gpg -o /usr/share/keyrings/proxmox.gpg
for p in pve pbs; do
	cat >/etc/apt/sources.list.d/$p.sources <<EOF
Types: deb
URIs: http://download.proxmox.com/debian/$p
Suites: trixie
Components: $p-no-subscription
Signed-By: /usr/share/keyrings/proxmox.gpg
EOF
done
echo "grub-pc grub-pc/install_devices multiselect /dev/vda" | debconf-set-selections
echo "postfix postfix/main_mailer_type select Local only" | debconf-set-selections
apt-get update -q
apt-get install -y -q -o Dpkg::Options::=--force-confold pve-manager qemu-server pve-container pve-cluster pve-firewall pve-ha-manager proxmox-backup-client
# the packages bring the paid repositories with them, which answer nobody without a subscription
rm -f /etc/apt/sources.list.d/pve-enterprise.sources
[ $n = 1 ] || { apt-get update -q; apt-get install -y -q proxmox-backup-server; }
rm -f /etc/apt/sources.list.d/pve-enterprise.sources /etc/apt/sources.list.d/pbs-enterprise.sources
touch /root/provisioned
