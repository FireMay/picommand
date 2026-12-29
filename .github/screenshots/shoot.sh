#!/bin/bash
# Läuft im Android-Emulator-Schritt: installiert die Debug-APK und nimmt die Screenshots auf.
set -x
PKG=de.firemay.picommand
DIR=$(cd "$(dirname "$0")" && pwd)
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell settings put global hide_error_dialogs 1 || true
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1 || true
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
# Keine Bildschirmtastatur in den Bildern (Eingaben laufen trotzdem per "input text")
for ime in $(adb shell ime list -s); do adb shell ime disable "$ime"; done
# Aufgeräumte Statusleiste
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1200
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false
adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 -e mobile hide
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false

tapfind() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  read -r x y < <(python3 "$DIR/find.py" /tmp/ui.xml "$1")
  [ -n "$x" ] && adb shell input tap "$x" "$y"
}
start() { # Sprache, Route
  adb shell am force-stop $PKG
  if [ -n "$2" ]; then adb shell am start -W -n $PKG/.MainActivity --ez demo_setup true --es demo_lang "$1" --es demo_route "$2"
  else adb shell am start -W -n $PKG/.MainActivity --ez demo_setup true --es demo_lang "$1"; fi
}
cap() {
  adb exec-out screencap -p > "shots/$1/$2.png"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  echo "TEXT $1/$2: $(python3 -c "import xml.etree.ElementTree as E;print(' | '.join(n.get('text') for n in E.parse('/tmp/ui.xml').iter('node') if n.get('text'))[:900])" 2>&1)"
}
PISSH="sshpass -p raspberry ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o LogLevel=ERROR -p 2222 pi@127.0.0.1"
# Beobachtet während des Laufs, ob das Passwort in der Prozessliste auftaucht
$PISSH "nohup sh -c 'while :; do ps axww -o args | grep -F \"echo \" | grep -F raspberry | grep -v grep >> /tmp/leak.txt; sleep 0.2; done' >/dev/null 2>&1 &"
# Rückfrage zum Host-Schlüssel: muss erscheinen, erst nach Bestätigung wird verbunden
mkdir -p shots/test
adb shell am start -W -n $PKG/.MainActivity --ez demo_setup true --es demo_lang de --es demo_route "device/demo1/info" --ez demo_ask true
sleep 25; cap test hostkey; tapfind "Ja, verbinden"; sleep 25; cap test hostkey-danach

if [ "$KURZTEST" = true ]; then
  # Alter Stand auf dem Pi: Skripte ohne Nummer, lesbare Sicherung und Compose-Datei -> Karte muss erscheinen und alles beheben
  $PISSH "sudo sh -c 'mkdir -p /mnt/ziel /opt/picommand-apps/x /usr/local/lib/picommand; echo \\#alt > /usr/local/bin/picommand-backup; echo \\#alt > /usr/local/bin/picommand-mqtt.sh; echo \\#alt > /usr/local/lib/picommand/picommand_mcp.py; echo geheim > /opt/picommand-apps/x/docker-compose.yml; echo TARGET=/mnt/ziel > /etc/picommand-backup.conf; touch /mnt/ziel/\$(hostname)-a.tar.gz /mnt/ziel/\$(hostname)-image-b.img.gz; chmod 644 /mnt/ziel/* /opt/picommand-apps/x/*'"
  zeige() { $PISSH "stat -c '%a %U:%G %n' /mnt/ziel/* /opt/picommand-apps/x/* /usr/local/bin/picommand-* /usr/local/lib/picommand/*; sudo head -n 2 /usr/local/bin/picommand-backup /usr/local/bin/picommand-mqtt.sh /usr/local/lib/picommand/picommand_mcp.py" | sed "s/^/SKRIPT $1 /"; }
  zeige vorher
  start de "device/demo1"; sleep 30; cap test skripte-vorher; tapfind "Jetzt aktualisieren"; sleep 25; cap test skripte-nachher
  zeige nachher
  # Desktop-Modus: erst ohne laufenden Desktop (Hinweis), dann mit
  $PISSH "pkill -x labwc"; sleep 3
  start de "device/demo1/desktop"; sleep 25; cap test desktop-aus
  $PISSH "nohup setsid ./desktop-test.sh > /tmp/labwc.log 2>&1 < /dev/null &"; sleep 25
  $PISSH "pgrep -a labwc; pgrep -a foot; tail -3 /tmp/labwc.log; wayvnc --version" | sed 's/^/DESK /'
  tapfind "Nochmal versuchen"; sleep 45; cap test desktop-an
  $PISSH "pgrep -a wayvnc; ss -tlnp | grep -c 5900" | sed 's/^/DESK /'
  read -r W H < <(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+' | tr x ' ')
  MX=$((W/2)); MY=$((H/2))
  tapfind "Tastatur"; sleep 3; adb shell input text "Hallo@Pi-schnell-getippt-1234567890"; sleep 2; adb shell input keyevent 66; sleep 5
  cap test desktop-tastatur
  tapfind "Tastatur"; sleep 3
  adb shell input tap $MX $MY; sleep 2                                  # Linksklick
  adb shell input swipe $MX $MY $((MX+150)) $((MY+100)) 300; sleep 2     # nur bewegen
  adb shell input tap $MX $MY; sleep 2                                  # Linksklick an neuer Stelle
  adb shell input swipe $MX $MY $MX $MY 1200; sleep 2                   # lange = Rechtsklick
  $PISSH "echo Getippt: \$(cat /tmp/getippt); echo Maus: \$(cat /tmp/maus)" | sed 's/^/DESK /'
  tapfind "Mehr"; sleep 2; cap test desktop-menue; tapfind "Auflösung ans Handy anpassen"; sleep 8
  $PISSH "XDG_RUNTIME_DIR=/run/user/\$(id -u) WAYLAND_DISPLAY=wayland-0 wlr-randr" | sed 's/^/DESK /'
  tapfind "Vollbild"; sleep 6; tapfind "Got it"; sleep 3; tapfind "Bedienleiste"; sleep 2; cap test desktop-vollbild; adb shell input keyevent 4; sleep 5; cap test desktop-zurueck
  adb shell input keyevent 4; sleep 10; cap test desktop-zu
  $PISSH "echo nach dem Schliessen: \$(pgrep -c wayvnc) wayvnc; ls /run/user/\$(id -u); XDG_RUNTIME_DIR=/run/user/\$(id -u) WAYLAND_DISPLAY=wayland-0 wlr-randr | grep current" | sed 's/^/DESK /'
  # Terminal: langes Drücken zeigt das Menü mit Einfügen
  start de "device/demo1/terminal"; sleep 20; adb shell input swipe $MX $MY $MX $MY 1200; sleep 2; cap test terminal-lang
  tapfind "Alles kopieren"; sleep 2; adb shell input swipe $MX $MY $MX $MY 1200; sleep 2; tapfind "Einfügen"; sleep 3; cap test terminal-eingefuegt
  for f in desktop-an desktop-tastatur desktop-vollbild desktop-menue terminal-lang; do
    python3 -c "from PIL import Image;i=Image.open('shots/test/$f.png').convert('RGB');i.thumbnail((620,620));i.save('/tmp/k.jpg',quality=45)" && echo "BILD $f $(base64 -w0 /tmp/k.jpg)"
  done
  for r in dashboard doctor files docker firewall samba logs drives backup tailscale ai; do start de "device/demo1/$r"; sleep 45; cap test "kurz-$r"; done
  start de "device/demo1/terminal"; sleep 20; tapfind "class:EditText"; sleep 2
  adb shell input text "expr%s40%s+%s2"; sleep 1; tapfind "Senden"; sleep 5; cap test kurz-terminal
  $PISSH "who; ps axo args | grep -c '^-bash'" | sed 's/^/SHELL /'
  # Direkteingabe in nano: schnell tippen, löschen, speichern
  tapfind "class:EditText"; sleep 1; adb shell input text "nano%s/tmp/direkt.txt"; tapfind "Senden"; sleep 6
  tapfind "class:EditText"; sleep 3; for i in 1 2 3; do adb shell input text "Schnell-getippter-Text-1234567890-$i-abc"; adb shell input keyevent 67 67 67; done; sleep 3; cap test nano
  tapfind "Tasten ▴"; sleep 2; tapfind "Strg+O"; sleep 2; tapfind "class:EditText"; adb shell input keyevent 66; sleep 3
  $PISSH "cat /tmp/direkt.txt" | sed 's/^/NANO /'
  start de "device/demo1/terminal"; sleep 20
  # Neues Eingabefeld: langer Befehl, Tastenfeld, Erklärung
  tapfind "class:EditText"; sleep 2; adb shell input text "sudo%sapt%sinstall%s--no-install-recommends%s-y%shtop%sncdu%stmux%sgit%scurl%srsync"; sleep 2; cap test term-lang
  tapfind "Tasten ▴"; sleep 3; cap test term-tasten
  tapfind "Tasten ▾"; sleep 2; tapfind "Leeren"; sleep 2; adb shell input tap $MX $((H/3)); sleep 1; adb shell input text "uptime"; sleep 1; cap test term-antippen
  # Demomodus und Auswahl beim Plus (Demo über den Dialog anlegen, wie ein Nutzer)
  start de ""; sleep 15; cap test liste; tapfind "Raspberry Pi hinzufügen"; sleep 3; cap test plus
  tapfind "Ich habe noch keinen Pi"; sleep 6; cap test demo-menue
  tapfind "Monitor"; sleep 25; cap test demo-monitor; adb shell input keyevent 4; sleep 2
  tapfind "Terminal"; sleep 5; tapfind "class:EditText"; sleep 1; adb shell input text "help"; tapfind "Senden"; sleep 1
  adb shell input text "uptime"; tapfind "Senden"; sleep 2; cap test demo-terminal; adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 2
  tapfind "Docker"; sleep 5; cap test demo-docker; adb shell input keyevent 4; sleep 2
  tapfind "Desktop"; sleep 4; cap test demo-desktop; adb shell input keyevent 4; sleep 2
  tapfind "Demo beenden"; sleep 4; cap test demo-ende
  start de "help/44-demo"; sleep 8; cap test hilfe-demo
  for f in kurz-terminal term-lang term-tasten term-antippen liste plus demo-menue demo-monitor demo-terminal demo-docker demo-desktop; do
    python3 -c "from PIL import Image;i=Image.open('shots/test/$f.png').convert('RGB');i.thumbnail((620,620));i.save('/tmp/k.jpg',quality=50)" && echo "BILD $f $(base64 -w0 /tmp/k.jpg)"
  done
  # Über-Seite, Einstellungen und Anleitung (Play-Store-Fassung: ohne Update-Suche und Spendenhinweis)
  for r in about settings help/34-einstellungen device/demo1/files; do start de "$r"; sleep 15; cap test "seite-$(basename $r)"; done
  start de ""; sleep 10; tapfind "class:ImageButton"; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; tapfind "Menü"; sleep 3; cap test seite-menue
  # Terminal bleibt im Hintergrund verbunden (Vordergrunddienst)
  start de "device/demo1/terminal"; sleep 20; adb shell input keyevent 3; sleep 60
  adb shell dumpsys activity services $PKG | grep -E "ServiceRecord|isForeground|foregroundServiceType|types=" | head -6 | sed 's/^/DIENST /'
  $PISSH "who" | sed 's/^/DIENST /'
  for L in de en; do
    start $L "device/demo1/terminal"; sleep 20; tapfind "class:EditText"; sleep 2
    adb shell input text "sudo%schmod%s-R%s777%s/var/www%s&&%srm%s-rf%s~/tmp"; sleep 2
    if [ $L = de ]; then tapfind "Erklären"; else tapfind "Explain"; fi; sleep 4; cap test erklaert-$L
    python3 -c "from PIL import Image;i=Image.open('shots/test/erklaert-$L.png').convert('RGB');i.save('/tmp/k.jpg',quality=88)" && echo "BILD gross-$L $(base64 -w0 /tmp/k.jpg)"
  done
  for f in nano seite-about seite-settings seite-files seite-menue; do
    python3 -c "from PIL import Image;i=Image.open('shots/test/$f.png').convert('RGB');i.thumbnail((620,620));i.save('/tmp/k.jpg',quality=50)" && echo "BILD $f $(base64 -w0 /tmp/k.jpg)"
  done
  adb logcat -d | grep -E "FATAL EXCEPTION|E AndroidRuntime: " | head -40 | sed 's/^/CRASH /'
  echo "LEAK Zeilen: $($PISSH "wc -l < /tmp/leak.txt")"
  exit 0
fi
for L in de en; do
  mkdir -p shots/$L
  # Erster Start: Verbindung aufbauen und Host-Schlüssel merken
  start $L "device/demo1/dashboard"; sleep 40
  start $L "";                               sleep 25; cap $L 01-geraete
  start $L "device/demo1";                   sleep 15; cap $L 02-menue
  start $L "device/demo1/dashboard";         sleep 35; cap $L 03-dashboard
  start $L "device/demo1/doctor";            sleep 75; cap $L 04-doktor
  start $L "device/demo1/appstore";          sleep 30; cap $L 05-appstore
  start $L "device/demo1/terminal";          sleep 20
  tapfind "class:EditText"; sleep 2; adb shell input text "htop"; adb shell input keyevent 66; sleep 12; cap $L 06-terminal
  adb shell input text "q"; sleep 3
  start $L "device/demo1/files";             sleep 20; cap $L 07-dateien
  start $L "device/demo1/docker";            sleep 30; cap $L 08-docker
  start $L "device/demo1/firewall";          sleep 35; cap $L 09-firewall
  start $L "device/demo1/samba";             sleep 30; cap $L 10-freigaben
  start $L "device/demo1/gpioprojects";      sleep 15; cap $L 11-gpio-projekte
  start $L "alerts";                         sleep 8;  cap $L 12-meldungen
  start $L "overview";                       sleep 35; cap $L 13-uebersicht
  start $L "device/demo1/info";              sleep 30; cap $L 14-info
  start $L "flash";                          sleep 10; cap $L 15-neuer-pi
  start $L "device/demo1/backup";            sleep 25; cap $L 16-backup
  start $L "help";                           sleep 8;  cap $L 17-hilfe
  # Befehls-Erklärer: Zeile im Eingabefeld des Terminals, dann "Erklären"
  start $L "device/demo1/terminal";          sleep 20
  tapfind "class:EditText"; sleep 2
  adb shell input text "sudo%schmod%s-R%s777%s/var/www%s&&%srm%s-rf%s~/tmp"; sleep 2
  if [ $L = de ]; then tapfind "Erklären"; else tapfind "Explain"; fi
  sleep 4; cap $L 18-befehl-erklaert
done
adb shell am broadcast -a com.android.systemui.demo -e command exit
ls -la shots/*
echo "LEAK Zeilen: $($PISSH "wc -l < /tmp/leak.txt")"
$PISSH "sudo journalctl _COMM=sudo --no-pager -o cat | grep COMMAND | cut -c1-160 | sort | uniq -c | sort -rn | head -8" | sed "s/^/SUDOLOG /"
