# Pi-Doktor
Der [Pi-Doktor](action:doctor) prüft deinen Pi in wenigen Sekunden und zeigt das Ergebnis als Ampel:
- **Grün** – alles in Ordnung
- **Gelb** – Hinweis, sollte man sich ansehen
- **Rot** – Problem, bitte beheben

## Was geprüft wird
- Stromversorgung (Unterspannung) und Drosselung
- Temperatur, Speicherplatz, Arbeitsspeicher und Auslagerung
- Abgestürzte Dienste
- Lese-/Schreibfehler der SD-Karte
- Ausstehende Updates und Neustart nach Updates
- Uhrzeit-Abgleich, Größe des Systemprotokolls
- SSH: Root-Anmeldung mit Passwort

## Reparieren
Wo es geht, steht ein Knopf dabei, z. B. **Aufräumen**, **Updates installieren** oder **Reparieren**. Vor jeder Reparatur fragt PiCommand nach. Unterspannung oder Hitze lassen sich nicht per Software beheben – dafür gibt es Tipps (Netzteil, Kühlung).
