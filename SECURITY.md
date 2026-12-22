# Sicherheit / Security

## Deutsch

**Schwachstelle gefunden?** Bitte nicht mit Details öffentlich posten. Wenn oben im Reiter „Security“ der Knopf „Report a vulnerability“ angezeigt wird, nutze ihn. Sonst öffne ein [Issue](https://github.com/FireMay/picommand/issues) nur mit dem Hinweis, dass du etwas gefunden hast. Behobene Schwachstellen stehen im Changelog. Unterstützt wird immer die neueste Version.

**Wie PiCommand arbeitet**
- Verbindung direkt vom Handy zum Pi per SSH, ohne eigenen Server, Konto, Werbung oder Tracking.
- Zugangsdaten liegen verschlüsselt auf dem Handy (Android Keystore). Ist der verschlüsselte Speicher nicht verfügbar, werden sie nicht gespeichert.
- Der Host-Schlüssel eines neuen Pi muss bestätigt werden, bevor das Passwort gesendet wird. Ändert er sich, bricht die App vor der Anmeldung ab.
- Das sudo-Passwort und sudo-Befehle werden über die Eingabe der SSH-Verbindung übergeben, nicht über die Kommandozeile.

**Andere Dienste, die je nach Funktion angesprochen werden:** GitHub (App-Updates), ntfy (Meldungen vom Pi), ipify (öffentliche IP), Cloudflare (Geschwindigkeitstest), Raspberry Pi (Images), dazu Docker, Tailscale und Paketquellen bei Installationen auf dem Pi.

**Grenzen:** PiCommand ist mit KI-Unterstützung entstanden und wurde nicht von unabhängiger Stelle geprüft. Die App kann auf dem Pi alles, was der eingetragene Benutzer darf.

## English

**Found a vulnerability?** Please do not post details publicly. If the "Security" tab shows a "Report a vulnerability" button, use it. Otherwise open an [issue](https://github.com/FireMay/picommand/issues) that only says you found something. Fixed vulnerabilities are listed in the changelog. Only the latest version is supported.

**How PiCommand works**
- Direct SSH connection from phone to Pi, without a server of our own, account, ads or tracking.
- Credentials are stored encrypted on the phone (Android Keystore). If encrypted storage is unavailable, they are not stored.
- The host key of a new Pi must be confirmed before the password is sent. If it changes, the app aborts before logging in.
- The sudo password and sudo commands are passed through the input of the SSH connection, not on the command line.

**Other services contacted depending on the feature:** GitHub (app updates), ntfy (messages from the Pi), ipify (public IP), Cloudflare (speed test), Raspberry Pi (images), plus Docker, Tailscale and package sources for installations on the Pi.

**Limits:** PiCommand was built with AI assistance and has not been independently audited. On the Pi, the app can do everything the configured user can do.
