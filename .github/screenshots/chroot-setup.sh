#!/bin/bash
set -ux
export DEBIAN_FRONTEND=noninteractive LC_ALL=C
printf '#!/bin/sh\nexit 101\n' > /usr/sbin/policy-rc.d; chmod +x /usr/sbin/policy-rc.d
id pi 2>/dev/null || useradd -m -s /bin/bash pi
usermod -s /bin/bash pi
mkdir -p /home/pi && cp -rn /etc/skel/. /home/pi/ 2>/dev/null
for g in sudo adm video gpio i2c spi plugdev users dialout netdev; do getent group $g >/dev/null && usermod -aG $g pi; done
echo 'pi:raspberry' | chpasswd
echo 'pi ALL=(ALL) NOPASSWD: ALL' > /etc/sudoers.d/010_pi-nopasswd; chmod 440 /etc/sudoers.d/010_pi-nopasswd
rm -f /etc/ssh/sshd_config.d/rename_user.conf
ssh-keygen -A
systemctl enable ssh
# cloud-init (Trixie-Erststart) abschalten – wir richten alles selbst ein
mkdir -p /etc/cloud && touch /etc/cloud/cloud-init.disabled
systemctl mask cloud-init.service cloud-init-local.service cloud-config.service cloud-final.service cloud-init-main.service cloud-init-network.service 2>/dev/null
systemctl disable userconfig regenerate_ssh_host_keys 2>/dev/null
systemctl mask userconfig.service 2>/dev/null
# Erstinstallations-Assistent abschalten
rm -f /etc/xdg/autostart/piwiz.desktop
apt-get update -qq
apt-get install -y -qq --no-install-recommends samba ufw fail2ban htop tmux docker.io
apt-get install -y -qq --no-install-recommends docker-cli || true
# Generischer Debian-Kernel für die QEMU-Maschine "virt" (schneller und zuverlässiger als die raspi-Nachbildung)
mkdir -p /etc/initramfs-tools/conf.d
echo MODULES=most > /etc/initramfs-tools/conf.d/zz-virt.conf
printf 'virtio_pci\nvirtio_blk\nvirtio_net\nvirtio_mmio\next4\n' >> /etc/initramfs-tools/modules
apt-get install -y -qq linux-image-arm64 initramfs-tools
KV=$(ls /lib/modules | grep -- '-arm64$' | sort -V | tail -1)
update-initramfs -c -k "$KV" || update-initramfs -u -k "$KV"
lsinitramfs /boot/initrd.img-$KV | grep -c virtio
ls -la /boot
# Pi-typische Werte, die es in der virtuellen Maschine nicht gibt (nur für die Demo-Screenshots)
mkdir -p /opt/picommand-demo
cat > /usr/local/bin/vcgencmd <<'V'
#!/bin/sh
case "$1" in
  measure_temp) t=$(cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null || echo 47000); awk -v t="$t" 'BEGIN{printf "temp=%.1f'"'"'C\n", t/1000}' ;;
  get_throttled) echo "throttled=0x0" ;;
  measure_clock) echo "frequency(48)=1800000000" ;;
  measure_volts) echo "volt=0.8500V" ;;
  get_mem) echo "$2=76M" ;;
  version) printf 'Nov 26 2026 10:12:31\nCopyright (c) 2012 Broadcom\nversion 8f2b1c0e (release) (embedded)\n' ;;
  *) echo "$1 ok" ;;
esac
V
chmod +x /usr/local/bin/vcgencmd
cat > /opt/picommand-demo/fake.sh <<'F'
#!/bin/sh
mkdir -p /run/fake/thermal/thermal_zone0 /run/fake/dt
printf 'Raspberry Pi 4 Model B Rev 1.5\0' > /run/fake/dt/model
printf '10000000e3a1b2c4\0' > /run/fake/dt/serial-number
echo cpu-thermal > /run/fake/thermal/thermal_zone0/type
echo 47200 > /run/fake/thermal/thermal_zone0/temp
mount --bind /run/fake/thermal /sys/class/thermal
[ -d /sys/firmware/devicetree/base ] && mount --bind /run/fake/dt /sys/firmware/devicetree/base
while true; do echo $((45500 + $(od -An -N2 -tu2 /dev/urandom) % 3500)) > /run/fake/thermal/thermal_zone0/temp; sleep 3; done
F
chmod +x /opt/picommand-demo/fake.sh
cat > /etc/systemd/system/picommand-demo.service <<'U'
[Unit]
Description=Demo-Werte fuer Screenshots
DefaultDependencies=no
After=local-fs.target
[Service]
ExecStart=/opt/picommand-demo/fake.sh
[Install]
WantedBy=multi-user.target
U
systemctl enable picommand-demo.service
usermod -aG docker pi
# Beispiel-Freigaben im Format von PiCommand
mkdir -p /srv/filme /home/pi/Dokumente /home/pi/Fotos /home/pi/Projekte/wetterstation /home/pi/Musik
cat > /etc/samba/picommand-shares.conf <<'S'
# Von PiCommand verwaltet – Freigaben bitte in der App ändern

[Filme]
   path = /srv/filme
   browseable = yes
   read only = no
   guest ok = no
   valid users = pi
   force user = pi
   create mask = 0664
   directory mask = 0775

[Dokumente]
   path = /home/pi/Dokumente
   browseable = yes
   read only = yes
   guest ok = no
   valid users = pi
   force user = pi
   create mask = 0664
   directory mask = 0775
S
printf '\n[global]\n   include = /etc/samba/picommand-shares.conf\n' >> /etc/samba/smb.conf
(echo raspberry; echo raspberry) | smbpasswd -s -a pi
# Beispieldateien
cat > /home/pi/Projekte/wetterstation/wetter.py <<'P'
#!/usr/bin/env python3
"""Liest den BME280 aus und schreibt die Werte alle 5 Minuten in eine CSV-Datei."""
import csv, time
from datetime import datetime

INTERVALL = 300

def lesen():
    return {"zeit": datetime.now().isoformat(timespec="seconds"), "temp": 21.4, "feuchte": 48.0}

while True:
    with open("wetter.csv", "a", newline="") as f:
        csv.DictWriter(f, fieldnames=["zeit", "temp", "feuchte"]).writerow(lesen())
    time.sleep(INTERVALL)
P
echo "# Wetterstation im Garten" > /home/pi/Projekte/wetterstation/README.md
echo "Einkaufsliste: Lötzinn, Jumper-Kabel, BME280" > /home/pi/Dokumente/notizen.txt
printf '#!/bin/bash\n# Tägliches Backup\nrsync -a /home/pi/Projekte /mnt/usb/backup/\n' > /home/pi/backup.sh; chmod +x /home/pi/backup.sh
for i in 1 2 3; do head -c 200000 /dev/urandom > /home/pi/Fotos/garten-0$i.jpg; done
head -c 3000000 /dev/urandom > /srv/filme/urlaub-2026.mp4
chown -R pi:pi /home/pi /srv/filme
# Zeitgesteuerte Aufgabe als Beispiel
echo '0 3 * * * /home/pi/backup.sh' | crontab -u pi -
# Desktop ohne Monitor für den Test des Desktop-Modus (gleiche Pakete wie auf dem Pi)
apt-get install -y -qq --no-install-recommends labwc wayvnc foot wlr-randr procps fonts-dejavu-core
apt-get install -y -qq --no-install-recommends pcmanfm rpd-wallpaper || true
dpkg-query -W labwc wayvnc || true
mkdir -p /var/lib/systemd/linger && touch /var/lib/systemd/linger/pi
mkdir -p /home/pi/.config/labwc
cat > /home/pi/maustest.sh <<'M'
#!/bin/sh
# Test: erste Zeile = Tastatur, danach alle Mausereignisse im Klartext mitschreiben
read -r z; printf '%s' "$z" > /tmp/getippt
stty raw -echo; printf '\033[?1000h\033[?1006h'
cat -v > /tmp/maus
M
chmod +x /home/pi/maustest.sh
cat > /home/pi/desktop-test.sh <<'M'
#!/bin/sh
export XDG_RUNTIME_DIR=/run/user/$(id -u) WLR_BACKENDS=headless WLR_RENDERER=pixman WLR_LIBINPUT_NO_DEVICES=1
exec labwc -s "foot -m /home/pi/maustest.sh"
M
chmod +x /home/pi/desktop-test.sh; chown -R pi:pi /home/pi
rm -f /usr/sbin/policy-rc.d
apt-get clean
