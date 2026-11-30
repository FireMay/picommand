# Probleme lösen
## „Anmeldung fehlgeschlagen“
- Benutzername und Passwort prüfen – Groß-/Kleinschreibung zählt („pi“ ist nicht „Pi“).
- Andere Tastatur (z. B. auf Tablets)? Unsichtbare Sonderzeichen können stören. Am einfachsten das Gerät per **QR-Code** vom Handy übertragen.

## „Pi nicht erreichbar“
- Ist der Pi eingeschaltet und im selben WLAN wie das Handy?
- Hat sich die IP geändert? **Netzwerk scannen** und ggf. eine feste IP einrichten.
- Ist SSH aktiviert? (siehe „Erste Schritte“)

## „Host-Schlüssel hat sich geändert“
Normal nach einer Neuinstallation des Pi: In [Verbindung bearbeiten](action:edit) den Schlüssel zurücksetzen. Hast du nichts neu installiert, nicht verbinden – dann könnte sich ein anderes Gerät als dein Pi ausgeben.

## Unterspannung ⚡
Das Netzteil liefert zu wenig Strom. Folgen: Abstürze, defekte SD-Karten. Verwende ein gutes Netzteil (offizielles Netzteil: 5 V/3 A, beim Pi 5: 5 V/5 A) und ein kurzes, dickes Kabel.

## Sensor liefert keine Werte
Verkabelung prüfen, Schnittstelle aktiviert? Python-Bibliothek installiert und in den Verbindungseinstellungen der richtige Python-Pfad eingetragen?
