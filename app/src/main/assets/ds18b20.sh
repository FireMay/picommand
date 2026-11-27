found=0
for d in /sys/bus/w1/devices/28-*; do
  [ -e "$d" ] || continue
  found=1
  id=$(basename "$d")
  if [ -r "$d/temperature" ]; then
    t=$(cat "$d/temperature")
  else
    t=$(grep -o 't=-\?[0-9]*' "$d/w1_slave" | cut -d= -f2)
  fi
  echo "$id $t"
done
[ "$found" = 1 ] || echo "NONE"
