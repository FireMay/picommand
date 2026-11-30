# Feste IP-Adresse einrichten
Damit der Pi immer unter derselben Adresse erreichbar ist, sollte er eine feste IP bekommen.

## Empfohlen: im Router reservieren
Das ist am einfachsten und am sichersten, weil am Pi nichts geändert wird.
- **FRITZ!Box:** Heimnetz → Netzwerk → beim Pi auf den Stift → Haken bei **„Diesem Netzwerkgerät immer die gleiche IPv4-Adresse zuweisen“** → Übernehmen.
- Andere Router haben meist eine ähnliche Funktion („DHCP-Reservierung“).

## Alternativ am Pi (Raspberry Pi OS Bookworm)
```
sudo nmtui
```
**Verbindung bearbeiten** → deine Verbindung → IPv4 auf **Manuell** stellen → Adresse, Gateway (Router-IP) und DNS eintragen.

Achtung: Bei einem Tippfehler ist der Pi danach nicht mehr erreichbar. Die Router-Lösung ist deshalb besser.
