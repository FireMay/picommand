#!/bin/bash
# Startet auf dem nachgebildeten Pi einen Desktop ohne Monitor und prüft das Startskript des Desktop-Modus.
S="sshpass -p raspberry ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o LogLevel=ERROR -p 2222 pi@127.0.0.1"
$S "nohup setsid ./desktop-test.sh > /tmp/labwc.log 2>&1 < /dev/null &"; sleep 15
$S "cat > /tmp/ds.sh" < app/src/main/assets/desktop_start.sh
$S "tail -5 /tmp/labwc.log; ls -la /run/user/1000; date +%s.%N; wayvnc --help > /dev/null 2>&1; date +%s.%N"
$S "mkdir -p /tmp/vt; XDG_RUNTIME_DIR=/run/user/1000 WAYLAND_DISPLAY=wayland-0 timeout 40 wayvnc -L debug -C /dev/null -S /tmp/vt/ctl -k gb -f 20 unix:/tmp/vt/vnc < /dev/null 2>&1 & sleep 30; ls -la /tmp/vt; wait" | cut -c1-240 | head -120
OUT=$($S "sleep 45 | timeout 60 sh -x /tmp/ds.sh 2>/tmp/ds.log; tail -25 /tmp/ds.log")
echo "$OUT"
echo "$OUT" | grep -q '^OK|' || exit 1
