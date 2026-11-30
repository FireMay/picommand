# Log in with an SSH key
An SSH key is more secure and more convenient than a password.

## How to
1. Open the device and tap [Edit connection](action:edit).
2. Tap **Generate & install SSH key**.
3. Done – from now on PiCommand logs in with the key.

The password stays saved because **sudo** commands may need it (e.g. reboot, updates).

## Advanced: disable password login
To allow keys only, set in `/etc/ssh/sshd_config`:
```
PasswordAuthentication no
```
and run `sudo systemctl restart ssh`. **Make sure key login works first** – otherwise you lock yourself out.
