#!/bin/sh
# After data.sh: a ZFS pool on both nodes, and an LVM thin pool and an NFS export and an SMB share on the first, all of them in files.
# For DisksTest. What is there already stays; after a restart of a node it has to be run again.
#   sh scripts/lab/disks.sh
set -eu
cd "$(dirname "$0")"
one() { sh lab.sh ssh 1 "$@"; }
two() { sh lab.sh ssh 2 "$@"; }
zfs='test -f /var/lib/tank.img || truncate -s 3G /var/lib/tank.img
zpool list tank >/dev/null 2>&1 || zpool import -d /var/lib/tank.img tank 2>/dev/null || zpool create -f tank /var/lib/tank.img
zpool list -H -o name,health tank'
one "$zfs" & two "$zfs" & wait
one 'test -f /var/lib/thin.img || truncate -s 3G /var/lib/thin.img
losetup -j /var/lib/thin.img | grep -q . || losetup -f /var/lib/thin.img
vgs labvg >/dev/null 2>&1 || { d=$(losetup -j /var/lib/thin.img | cut -d: -f1); pvcreate -q "$d"; vgcreate -q labvg "$d"; lvcreate -q -L 2G -T labvg/thin; }
vgchange -q -ay labvg; lvs --noheadings -o lv_name,lv_size labvg'
one 'set -e; dpkg -s nfs-kernel-server >/dev/null 2>&1 || { apt-get update -qq; DEBIAN_FRONTEND=noninteractive apt-get install -qq -y nfs-kernel-server >/dev/null; }
mkdir -p /srv/nfs /etc/exports.d; echo "/srv/nfs 10.10.0.0/24(rw,sync,no_subtree_check,no_root_squash)" >/etc/exports.d/lab.exports; systemctl restart nfs-server; exportfs'
one 'set -e; dpkg -s samba >/dev/null 2>&1 || { apt-get update -qq; DEBIAN_FRONTEND=noninteractive apt-get install -qq -y samba smbclient >/dev/null; }
mkdir -p /srv/smb; id lab >/dev/null 2>&1 || useradd -M -s /usr/sbin/nologin lab; chown lab /srv/smb
printf "pylon-lab\npylon-lab\n" | smbpasswd -s -a lab >/dev/null
printf "[global]\nserver role = standalone server\n[lab]\npath = /srv/smb\nread only = no\nvalid users = lab\n" >/etc/samba/smb.conf; systemctl restart smbd; echo "smb $(systemctl is-active smbd)"'
echo "lab disks: done"
