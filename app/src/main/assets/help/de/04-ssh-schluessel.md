# Anmelden mit SSH-Schlüssel
Ein SSH-Schlüssel ist sicherer und bequemer als ein Passwort.

## So geht's
1. Öffne das Gerät und tippe auf [Verbindung bearbeiten](action:edit).
2. Tippe auf **SSH-Schlüssel erzeugen & installieren**.
3. Fertig – ab jetzt meldet sich PiCommand mit dem Schlüssel an.

Das Passwort bleibt gespeichert, weil es für **sudo**-Befehle gebraucht werden kann (z. B. Neustart, Updates).

## Passwort-Anmeldung abschalten
Wenn die Schlüssel-Anmeldung klappt, kannst du in [Verbindung bearbeiten](action:edit) unter **Passwort-Anmeldung am Pi** auf **Abschalten** tippen. Dann kommt niemand mehr mit einem erratenen Passwort auf den Pi.

- PiCommand testet vorher, ob die Anmeldung per Schlüssel wirklich funktioniert – sonst wird nichts geändert
- **Wieder erlauben** macht es jederzeit rückgängig
- Achtung: Andere Programme oder Rechner, die sich bisher mit Passwort angemeldet haben, brauchen dann ebenfalls einen Schlüssel

Technisch legt PiCommand dafür die Datei `/etc/ssh/sshd_config.d/10-picommand.conf` an.
