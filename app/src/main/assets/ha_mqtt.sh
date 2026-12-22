#!/bin/bash
# PiCommand-Skript 2 (Nummer bei jeder Änderung erhöhen)
# PiCommand -> Home Assistant (MQTT-Discovery)
export LC_ALL=C  # einheitliche Ausgabe unabhängig von der Systemsprache
# Wird von picommand-mqtt.timer regelmäßig aufgerufen. Einstellungen: /etc/picommand-mqtt.conf
# Aufruf:  picommand-mqtt.sh            Werte senden (und Geräte-Erkennung stündlich auffrischen)
#          picommand-mqtt.sh listen     auf Knöpfe aus Home Assistant warten (Neustart/Herunterfahren)
#          picommand-mqtt.sh remove     Gerät aus Home Assistant entfernen
CONF=/etc/picommand-mqtt.conf
[ -r "$CONF" ] || { echo "Keine Konfiguration $CONF" >&2; exit 1; }
. "$CONF"
ARGS=(-h "$BROKER" -p "${PORT:-1883}")
# Zugangsdaten über eine nur für root lesbare Datei statt in der (für alle sichtbaren) Kommandozeile
if [ -n "$MUSER" ]; then
  CRED=$(umask 077; mktemp -d /run/picommand-mqtt.XXXXXX) || exit 1
  trap 'rm -rf "$CRED"' EXIT
  trap 'exit 143' TERM INT
  for c in mosquitto_pub mosquitto_sub; do printf '%s\n' "-u $MUSER" "-P $MPASS" > "$CRED/$c"; chmod 600 "$CRED/$c"; done
  export XDG_CONFIG_HOME="$CRED"
fi
BASE="picommand/$NODE"
EXP=$(( ${INTERVAL:-60} * 3 ))
STAMP=/run/picommand-mqtt.discovery

pub() { mosquitto_pub "${ARGS[@]}" -i "picommand-$NODE-$$" "$@"; }

SENSORS="temp cpu mem disk uptime updates ip wifi"

if [ "$1" = "listen" ]; then
  while true; do
    mosquitto_sub "${ARGS[@]}" -i "picommand-$NODE-cmd" -R -t "$BASE/cmd" | while read -r c; do
      case "$c" in
        reboot) logger "PiCommand: Neustart aus Home Assistant"; systemctl reboot ;;
        shutdown) logger "PiCommand: Herunterfahren aus Home Assistant"; systemctl poweroff ;;
      esac
    done
    sleep 10
  done
fi

if [ "$1" = "remove" ]; then
  for s in $SENSORS; do pub -r -n -t "homeassistant/sensor/$NODE/$s/config"; done
  pub -r -n -t "homeassistant/binary_sensor/$NODE/throttled/config"
  pub -r -n -t "homeassistant/button/$NODE/reboot/config"
  pub -r -n -t "homeassistant/button/$NODE/shutdown/config"
  rm -f "$STAMP"
  exit 0
fi

# ---------- Geräte-Erkennung (beim Start und stündlich) ----------
if [ ! -f "$STAMP" ] || [ $(( $(date +%s) - $(stat -c %Y "$STAMP") )) -gt 3600 ]; then
  model=$(tr -d '\0' < /proc/device-tree/model 2>/dev/null | tr -d '"\\')
  os=$( (. /etc/os-release 2>/dev/null; echo "$PRETTY_NAME") | tr -d '"\\')
  DEV="\"device\":{\"identifiers\":[\"picommand_$NODE\"],\"name\":\"$NAME\",\"manufacturer\":\"Raspberry Pi\",\"model\":\"${model:-Raspberry Pi}\",\"sw_version\":\"$os\"}"
  cfg() { # komponente id json
    pub -r -t "homeassistant/$1/$NODE/$2/config" -m "{\"unique_id\":\"picommand_${NODE}_$2\",\"object_id\":\"${NODE}_$2\",$3,$DEV}"
  }
  sensor() { # id name einheit klasse icon
    local x="\"name\":\"$2\",\"state_topic\":\"$BASE/state\",\"value_template\":\"{{ value_json.$1 }}\",\"expire_after\":$EXP"
    [ -n "$3" ] && x="$x,\"unit_of_measurement\":\"$3\",\"state_class\":\"measurement\""
    [ -n "$4" ] && x="$x,\"device_class\":\"$4\""
    [ -n "$5" ] && x="$x,\"icon\":\"$5\""
    cfg sensor "$1" "$x"
  }
  sensor temp "CPU-Temperatur" "°C" temperature ""
  sensor cpu "CPU-Auslastung" "%" "" "mdi:chip"
  sensor mem "RAM-Belegung" "%" "" "mdi:memory"
  sensor disk "Speicherplatz belegt" "%" "" "mdi:harddisk"
  sensor uptime "Laufzeit" "h" duration ""
  sensor updates "Verfügbare Updates" "" "" "mdi:package-up"
  sensor ip "IP-Adresse" "" "" "mdi:ip-network"
  if [ "$(awk 'END{print NR}' /proc/net/wireless 2>/dev/null)" -gt 2 ] 2>/dev/null; then
    sensor wifi "WLAN-Signal" "dBm" signal_strength ""
  else
    pub -r -n -t "homeassistant/sensor/$NODE/wifi/config"
  fi
  cfg binary_sensor throttled "\"name\":\"Unterspannung / Drosselung\",\"state_topic\":\"$BASE/state\",\"value_template\":\"{{ value_json.throttled }}\",\"payload_on\":\"1\",\"payload_off\":\"0\",\"device_class\":\"problem\",\"expire_after\":$EXP"
  if [ "$BUTTONS" = "1" ]; then
    cfg button reboot "\"name\":\"Neustart\",\"command_topic\":\"$BASE/cmd\",\"payload_press\":\"reboot\",\"device_class\":\"restart\""
    cfg button shutdown "\"name\":\"Herunterfahren\",\"command_topic\":\"$BASE/cmd\",\"payload_press\":\"shutdown\",\"icon\":\"mdi:power\""
  else
    pub -r -n -t "homeassistant/button/$NODE/reboot/config"
    pub -r -n -t "homeassistant/button/$NODE/shutdown/config"
  fi
  touch "$STAMP"
fi

# ---------- Messwerte ----------
t=$(awk '{printf "%.1f", $1/1000}' /sys/class/thermal/thermal_zone0/temp 2>/dev/null)
read -r _ u1 n1 s1 i1 w1 _ < /proc/stat; sleep 1; read -r _ u2 n2 s2 i2 w2 _ < /proc/stat
b1=$((u1+n1+s1)); b2=$((u2+n2+s2)); tot=$(( (b2+i2+w2) - (b1+i1+w1) ))
cpu=$(( tot > 0 ? (b2-b1)*100/tot : 0 ))
mem=$(free | awk '/Mem:/{if ($2>0) printf "%.0f", ($2-$7)*100/$2}')
disk=$(df -P / | awk 'NR==2{gsub("%","",$5); print $5}')
up=$(awk '{printf "%.1f", $1/3600}' /proc/uptime)
th=$(vcgencmd get_throttled 2>/dev/null | cut -d= -f2)
thr=0; [ -n "$th" ] && [ $(( th & 0x5 )) -ne 0 ] && thr=1
ip=$(hostname -I 2>/dev/null | awk '{print $1}')
wifi=$(awk 'NR==3{gsub("\\.","",$4); print $4}' /proc/net/wireless 2>/dev/null)
UF=/var/tmp/picommand-updates
if [ ! -f "$UF" ] || [ $(( $(date +%s) - $(stat -c %Y "$UF") )) -gt 3600 ]; then
  apt-get -s -o Debug::NoLocking=1 upgrade 2>/dev/null | grep -c '^Inst' > "$UF"
fi
upd=$(cat "$UF" 2>/dev/null)

pub -t "$BASE/state" -m "{\"temp\":${t:-null},\"cpu\":${cpu:-null},\"mem\":${mem:-null},\"disk\":${disk:-null},\"uptime\":${up:-null},\"updates\":${upd:-null},\"throttled\":\"$thr\",\"ip\":\"$ip\",\"wifi\":${wifi:-null}}"
