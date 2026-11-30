# Anmelden mit SSH-Schlüssel
Ein SSH-Schlüssel ist sicherer und bequemer als ein Passwort.

## So geht's
1. Öffne das Gerät und tippe auf [Verbindung bearbeiten](action:edit).
2. Tippe auf **SSH-Schlüssel erzeugen & installieren**.
3. Fertig – ab jetzt meldet sich PiCommand mit dem Schlüssel an.

Das Passwort bleibt gespeichert, weil es für **sudo**-Befehle gebraucht werden kann (z. B. Neustart, Updates).

## Für Fortgeschrittene: Passwort-Anmeldung abschalten
Wenn du nur noch Schlüssel erlauben willst, in `/etc/ssh/sshd_config` setzen:
```
PasswordAuthentication no
```
und `sudo systemctl restart ssh`. **Vorher sicherstellen, dass die Schlüssel-Anmeldung funktioniert** – sonst sperrst du dich aus.
