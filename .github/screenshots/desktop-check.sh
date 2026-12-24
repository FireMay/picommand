#!/bin/bash
# Startet auf dem nachgebildeten Pi einen Desktop ohne Monitor und prüft das Startskript des Desktop-Modus.
S="sshpass -p raspberry ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o LogLevel=ERROR -p 2222 pi@127.0.0.1"
$S "nohup setsid ./desktop-test.sh > /tmp/labwc.log 2>&1 < /dev/null &"; sleep 15
$S "cat > /tmp/ds.sh" < app/src/main/assets/desktop_start.sh
OUT=$($S "(for i in 1 2 3; do printf .; sleep 8; done) | timeout 90 sh -x /tmp/ds.sh 2>/tmp/ds.log; tail -12 /tmp/ds.log")
echo "$OUT"
echo "$OUT" | grep -q '^OK|' || exit 1
