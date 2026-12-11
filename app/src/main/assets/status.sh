# Einheitliche Ausgabe unabhängig von der Systemsprache (z. B. „Speicher:“ statt „Mem:“, Komma statt Punkt)
export LC_ALL=C
t=$(cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null || echo 0)
d=$(df -P / | awk 'NR==2{gsub("%","",$5); print $5}')
th=$(vcgencmd get_throttled 2>/dev/null | cut -d= -f2)
c=$( (head -1 /proc/stat; sleep 1; head -1 /proc/stat) | awk '{s=0; for(i=2;i<=NF;i++) s+=$i; idle=$5+$6; if (NR==1) {s1=s; i1=idle} else {dt=s-s1; if (dt>0) printf "%.0f", 100*(dt-(idle-i1))/dt; else print 0}}')
m=$(free | awk '/Mem:/{if ($2>0) printf "%.0f", ($2-$7)*100/$2}')
u=$(cut -d. -f1 /proc/uptime)
echo "STATUS|$t|$d|${th:-0x0}|$c|$m|$u"
