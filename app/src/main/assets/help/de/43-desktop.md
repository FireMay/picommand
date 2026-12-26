# Desktop auf dem Handy
Mit [Desktop](action:desktop) siehst du die normale Oberfläche deines Pi auf dem Handy und bedienst sie mit Maus und Tastatur. Ein Monitor am Pi ist nicht nötig.

## Voraussetzungen
- **Raspberry Pi OS mit Desktop**, ab Version 12 (Bookworm). Mit Raspberry Pi OS Lite und LibreELEC geht es nicht.
- Der Desktop läuft unter demselben Benutzer, mit dem PiCommand verbunden ist.

## Bedienung
- **Finger bewegen** – Mauszeiger bewegen, wie auf einem Touchpad
- **Antippen** – Linksklick, zweimal tippen ist ein Doppelklick
- **Lange drücken und loslassen** oder **mit zwei Fingern tippen** – Rechtsklick
- **Lange drücken und ziehen** – Fenster verschieben oder Text markieren
- **Zwei Finger hoch oder runter** – scrollen
- **Zwei Finger auseinander oder zusammen** – vergrößern und verkleinern. Vergrößert wandert das Bild mit der Maus mit
- **Mit drei Fingern tippen** – Tastatur ein- und ausblenden

Im Vollbild findest du die Knöpfe hinter dem kleinen Pfeil am linken Rand.

Im Menü oben rechts kannst du auf **Direkt antippen** umstellen. Dann klickst du genau da, wo dein Finger ist.

## Text kopieren
- **Text vom Handy eintippen** – tippt die Zwischenablage des Handys auf dem Pi ein
- **Kopierten Text vom Pi holen** – legt den zuletzt auf dem Pi kopierten Text in die Zwischenablage des Handys

## Gut zu wissen
- Auf einem Pi mit wenig Arbeitsspeicher (zum Beispiel Pi Zero 2 W) besser keinen Browser öffnen.
- Für Videos und Spiele ist der Desktop-Modus zu langsam. Ton wird nicht übertragen.
- Ohne Monitor am Pi kannst du im Menü die **Auflösung ans Handy anpassen**. Beim Schließen stellt PiCommand die alte wieder ein.

## Sicherheit
Bild und Eingaben laufen komplett durch die verschlüsselte SSH-Verbindung. PiCommand öffnet dafür keinen Port im Netzwerk. Sobald du den Desktop schließt, endet auch die Übertragung auf dem Pi.
