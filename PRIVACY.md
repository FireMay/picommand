# Datenschutzerklärung für PiCommand

*(English version below)*

Stand: 29. Dezember 2026

**Verantwortlich:** Nils Oldenburg, Deutschland, E-Mail: betabude@gmx.de

## Kurz gesagt
PiCommand hat keine Werbung, kein Nutzerkonto, keine Statistik und kein Tracking. Es gibt keinen Server von mir, an den die App Daten schickt. Ich bekomme keine Daten von dir, außer du schreibst mir selbst.

## Was auf deinem Handy gespeichert wird
- Deine eingetragenen Geräte: Name, Adresse, Benutzername und Passwort oder SSH-Schlüssel
- Deine Einstellungen, eigenen Befehle, Messwerte für Verlauf und Warnungen sowie der Meldungs-Verlauf

Die Zugangsdaten werden verschlüsselt gespeichert. Alles bleibt auf deinem Handy, bis du das Gerät in der App löschst oder die App deinstallierst. Eine Sicherungsdatei entsteht nur, wenn du sie selbst anlegst. Sie ist mit deinem Passwort verschlüsselt.

## Verbindungen zu deinen eigenen Geräten
Die App verbindet sich direkt und verschlüsselt (SSH) mit den Geräten, die du einträgst. Der Netzwerk-Scan sucht nur in deinem eigenen Netzwerk und nur, wenn du ihn startest.

## Andere Dienste
Diese Dienste werden nur angesprochen, wenn du die jeweilige Funktion benutzt. Dabei sehen sie wie bei jedem Aufruf im Internet mindestens deine IP-Adresse:

- **ntfy** (ntfy.sh oder dein eigener Server): Meldungen vom Pi aufs Handy, wenn du sie einrichtest. Der Text der Meldungen läuft über diesen Dienst.
- **ipify.org**: zeigt deine öffentliche IP-Adresse an (der Aufruf kommt von deinem Pi)
- **Cloudflare** (speed.cloudflare.com): Geschwindigkeitstest (der Aufruf kommt von deinem Pi)
- **Raspberry Pi** (raspberrypi.com): Herunterladen des Betriebssystems beim Einrichten einer SD-Karte
- **GitHub**: wenn du Quellcode, Datenschutzseite oder „Feedback / Fehler melden“ öffnest. Fehlerberichte sind auf GitHub öffentlich. Du siehst den Text vorher und schickst ihn selbst ab. Die Version von GitHub (nicht die aus dem Play Store) kann dort außerdem nach Updates suchen.
- Installierst du über die App etwas auf deinem Pi (zum Beispiel Docker, Tailscale oder einen KI-Zugang), lädt der Pi die Programme bei den jeweiligen Anbietern. Dafür gelten deren Bedingungen.

## Berechtigungen
- **Internet und Netzwerk:** Verbindung zu deinen Geräten
- **Benachrichtigungen:** Warnungen und laufende Terminals
- **Dienst im Vordergrund:** hält ein geöffnetes Terminal oder einen Web-Tunnel offen, wenn du die App wechselst
- **Kamera:** nur zum Scannen von QR-Codes. Es werden keine Bilder gespeichert oder verschickt.
- **Fingerabdruck / Gesicht:** für die App-Sperre. Die App selbst bekommt diese Daten nie zu sehen, das prüft Android.
- **Start nach Neustart des Handys:** damit die Überwachung weiterläuft, wenn du sie eingeschaltet hast

## Deine Rechte
Du hast nach der DSGVO unter anderem das Recht auf Auskunft, Berichtigung und Löschung und kannst dich bei einer Datenschutzbehörde beschweren. Da ich keine Daten aus der App bekomme, betrifft das nur Nachrichten, die du mir schickst. Schreib mir dazu einfach eine E-Mail.

Lädst du die App im Google Play Store, verarbeitet Google dabei eigene Daten, siehe https://policies.google.com/privacy

## Änderungen
Ändert sich etwas an der App, passe ich diese Seite an. Das Datum oben zeigt den Stand.

---

# Privacy policy for PiCommand

As of: 29 December 2026

**Responsible:** Nils Oldenburg, Germany, email: betabude@gmx.de

## In short
PiCommand has no ads, no user account, no statistics and no tracking. There is no server of mine that the app sends data to. I receive no data from you unless you write to me yourself.

## What is stored on your phone
- The devices you add: name, address, user name and password or SSH key
- Your settings, custom commands, readings for history and warnings, and the alert history

Credentials are stored encrypted. Everything stays on your phone until you delete the device in the app or uninstall the app. A backup file is only created if you make one yourself. It is encrypted with your password.

## Connections to your own devices
The app connects directly and encrypted (SSH) to the devices you add. The network scan only searches your own network and only when you start it.

## Other services
These services are only contacted when you use the feature in question. As with any request on the internet, they see at least your IP address:

- **ntfy** (ntfy.sh or your own server): messages from the Pi to your phone, if you set them up. The text of the messages passes through this service.
- **ipify.org**: shows your public IP address (the request comes from your Pi)
- **Cloudflare** (speed.cloudflare.com): speed test (the request comes from your Pi)
- **Raspberry Pi** (raspberrypi.com): download of the operating system when setting up an SD card
- **GitHub**: when you open the source code, the privacy page or "Feedback / report a bug". Bug reports on GitHub are public. You see the text first and send it yourself. The version from GitHub (not the one from the Play Store) can also check for updates there.
- If you use the app to install something on your Pi (for example Docker, Tailscale or AI access), the Pi downloads the programs from the respective providers. Their terms apply.

## Permissions
- **Internet and network:** connection to your devices
- **Notifications:** warnings and running terminals
- **Foreground service:** keeps an open terminal or web tunnel alive when you switch apps
- **Camera:** only for scanning QR codes. No pictures are stored or sent.
- **Fingerprint / face:** for the app lock. The app never sees this data, Android does the check.
- **Start after phone reboot:** so that monitoring continues if you turned it on

## Your rights
Under the GDPR you have, among others, the right to access, rectification and erasure, and you can complain to a data protection authority. As I receive no data from the app, this only concerns messages you send me. Just write me an email.

If you download the app from the Google Play Store, Google processes data of its own, see https://policies.google.com/privacy

## Changes
If something about the app changes, I update this page. The date above shows its status.
