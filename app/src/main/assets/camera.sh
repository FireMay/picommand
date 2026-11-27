W="$1"; H="$2"
if command -v rpicam-still >/dev/null 2>&1; then
  rpicam-still -n -t 300 --width "$W" --height "$H" -e jpg -o - 2>/dev/null
elif command -v libcamera-still >/dev/null 2>&1; then
  libcamera-still -n -t 300 --width "$W" --height "$H" -e jpg -o - 2>/dev/null
elif command -v raspistill >/dev/null 2>&1; then
  raspistill -n -t 300 -w "$W" -h "$H" -o - 2>/dev/null
elif command -v fswebcam >/dev/null 2>&1 && [ -e /dev/video0 ]; then
  fswebcam -q --no-banner -r "${W}x${H}" --jpeg 85 - 2>/dev/null
else
  echo "Keine Kamera-Software gefunden (rpicam-still, libcamera-still, raspistill oder fswebcam)." >&2
  exit 3
fi
