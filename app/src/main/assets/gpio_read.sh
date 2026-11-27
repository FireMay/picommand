if command -v pinctrl >/dev/null 2>&1; then
  echo TOOL=pinctrl
  pinctrl get 0-27 2>&1 || sudo -n pinctrl get 0-27 2>&1
elif command -v raspi-gpio >/dev/null 2>&1; then
  echo TOOL=raspi-gpio
  raspi-gpio get 2>&1 || sudo -n raspi-gpio get 2>&1
else
  echo TOOL=none
fi
