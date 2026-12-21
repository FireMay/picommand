#!/bin/bash
# Startet den nachgebildeten Pi im Hintergrund und wartet auf SSH (Port 2222 auf dem Runner).
set -x
cd ~/pi
nohup qemu-system-aarch64 -M virt -cpu cortex-a72 -smp 4 -m 2G \
  -kernel vmlinuz -initrd initrd.img \
  -append "root=/dev/vda2 rw rootwait console=ttyAMA0" \
  -drive file=os.img,format=raw,if=virtio \
  -device virtio-net-pci,netdev=net0 -netdev user,id=net0,hostfwd=tcp::2222-:22 \
  -display none -serial file:serial.log > qemu.log 2>&1 &
S="sshpass -p raspberry ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o ConnectTimeout=10 -p 2222 pi@127.0.0.1"
for i in $(seq 1 90); do
  if $S true 2>/dev/null; then echo "Pi bereit nach $((i*10)) s"; break; fi
  [ $((i % 6)) = 0 ] && tail -4 serial.log
  grep -q "Dropping to a shell" serial.log && break
  sleep 10
done
$S 'uname -a; cat /proc/device-tree/model; echo; ip -br a' || { tail -150 serial.log; exit 1; }
# Firewall und Docker-Container für realistische Bildschirme
$S 'sudo ufw allow 22/tcp && sudo ufw allow 445/tcp && sudo ufw allow from 192.168.178.0/24 to any port 1883 proto tcp && sudo ufw --force enable' || true
$S 'sudo systemctl enable --now docker && sudo timeout 900 docker run -d --name mosquitto --restart unless-stopped -p 1883:1883 eclipse-mosquitto:2 mosquitto -c /mosquitto-no-auth.conf' || true
$S 'sudo timeout 600 docker run -d --name nginx --restart unless-stopped -p 8080:80 nginx:alpine' || true
$S 'sudo docker ps; sudo ufw status' || true
