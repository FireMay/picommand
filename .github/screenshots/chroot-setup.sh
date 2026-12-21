#!/bin/bash
set -ux
export DEBIAN_FRONTEND=noninteractive LC_ALL=C
printf '#!/bin/sh\nexit 101\n' > /usr/sbin/policy-rc.d; chmod +x /usr/sbin/policy-rc.d
id pi 2>/dev/null || useradd -m -s /bin/bash pi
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
# Erstinstallations-Assistent abschalten
rm -f /etc/xdg/autostart/piwiz.desktop
apt-get update -qq
apt-get install -y -qq --no-install-recommends samba ufw fail2ban htop tmux docker.io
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
rm -f /usr/sbin/policy-rc.d
apt-get clean
