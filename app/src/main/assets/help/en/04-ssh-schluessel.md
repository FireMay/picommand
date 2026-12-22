# Log in with an SSH key
An SSH key is more secure and more convenient than a password.

## How to
1. Open the device and tap [Edit connection](action:edit).
2. Tap **Generate & install SSH key**.
3. Done – from now on PiCommand logs in with the key.

The password stays saved because **sudo** commands may need it (e.g. reboot, updates).

## Disable password login
Once key login works, open [Edit connection](action:edit) and tap **Disable** under **Password login on the Pi**. Then nobody can get onto the Pi with a guessed password.

- PiCommand first tests whether key login really works – otherwise nothing is changed
- **Allow again** undoes it at any time
- Note: other programs or computers that logged in with a password will then need a key too

Technically PiCommand creates the file `/etc/ssh/sshd_config.d/10-picommand.conf`.

## "Is this your Pi?"
On the first connection PiCommand shows the fingerprint of the Pi and only sends the password after you confirm. This way you notice if another device pretends to be your Pi. To compare directly on the Pi:
```
ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub
```
