# sudo und das Passwort
Manche Aktionen brauchen Administratorrechte, z. B. Neustart, Updates, Dienste starten oder config.txt bearbeiten. Dafür nutzt PiCommand **sudo**.

- Bei Raspberry Pi OS darf der erste Benutzer sudo meist **ohne Passwort** benutzen.
- Ist das bei dir nicht so, trage das Passwort in [Verbindung bearbeiten](action:edit) ein. PiCommand übergibt es dann automatisch.
- Das Passwort wird verschlüsselt auf dem Handy gespeichert. Geht das auf einem Handy nicht, speichert PiCommand es gar nicht und sagt dir Bescheid.
- Auf dem Pi erscheint es weder in der Prozessliste noch im sudo-Protokoll.

## Fehlermeldung „sudo: a password is required“
Das Passwort fehlt oder ist falsch. Prüfe es in den Verbindungseinstellungen.
