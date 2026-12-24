#!/bin/bash
# Baut ein Raspberry-Pi-OS-Image für QEMU (raspi3b) mit Benutzer pi/raspberry, SSH und Beispieldaten.
set -euxo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
sudo apt-get update -qq
sudo apt-get install -y -qq python3-pil qemu-system-arm qemu-utils xz-utils sshpass cloud-guest-utils
sudo apt-get install -y -qq qemu-user-static binfmt-support || sudo apt-get install -y -qq qemu-user qemu-user-binfmt
ls /proc/sys/fs/binfmt_misc/ | grep -i aarch64
mkdir -p ~/pi && cd ~/pi
curl -fsSL -o os.img.xz https://downloads.raspberrypi.com/raspios_lite_arm64_latest
xz -d -T0 os.img.xz
qemu-img resize -f raw os.img 8G
LOOP=$(sudo losetup -fP --show os.img)
sudo growpart "$LOOP" 2 || true
sudo e2fsck -fy "${LOOP}p2" || true
sudo resize2fs "${LOOP}p2"
mkdir -p root
sudo mount "${LOOP}p2" root
BOOT=root/boot/firmware; [ -d "$BOOT" ] || BOOT=root/boot
sudo mount "${LOOP}p1" "$BOOT"
for d in dev dev/pts proc sys; do sudo mount --bind /$d root/$d; done
sudo rm -f root/etc/resolv.conf.bak; sudo cp -L root/etc/resolv.conf root/etc/resolv.conf.bak 2>/dev/null || true
sudo rm -f root/etc/resolv.conf; sudo cp /etc/resolv.conf root/etc/resolv.conf
sudo cp "$HERE/chroot-setup.sh" root/tmp/setup.sh
sudo chroot root /bin/bash /tmp/setup.sh
sudo cp "$(ls root/boot/vmlinuz-*-arm64 | sort -V | tail -1)" vmlinuz
sudo cp "$(ls root/boot/initrd.img-*-arm64 | sort -V | tail -1)" initrd.img
sudo chown "$USER" vmlinuz initrd.img
sudo rm -f root/tmp/setup.sh root/etc/resolv.conf
[ -f root/etc/resolv.conf.bak ] && sudo mv root/etc/resolv.conf.bak root/etc/resolv.conf || true
for d in sys proc dev/pts dev; do sudo umount -l root/$d; done
sudo umount "$BOOT"; sudo umount root
sudo losetup -d "$LOOP"
ls -la
