# Einheitliche Ausgabe unabhängig von der Systemsprache (z. B. „Speicher:“ statt „Mem:“, Komma statt Punkt)
export LC_ALL=C
head -1 /proc/stat
echo ---
cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null || echo 0
echo ---
free -b | awk '/Mem:/{print $2" "$3" "$7} /Swap:/{print $2" "$3}'
echo ---
df -B1 / | awk 'NR==2{print $2" "$3}'
echo ---
awk 'NR>2 && $1!="lo:" {rx+=$2; tx+=$10} END{print rx" "tx}' /proc/net/dev
echo ---
cut -d' ' -f1 /proc/uptime
echo ---
cut -d' ' -f1-3 /proc/loadavg
echo ---
if command -v vcgencmd >/dev/null 2>&1; then vcgencmd measure_clock arm | cut -d= -f2; else cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq 2>/dev/null | awk '{print $1*1000}'; fi
echo ---
nproc
