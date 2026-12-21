# KI-Zugang (Claude, ChatGPT & Co.)
Mit dem [KI-Zugang](action:ai) verbindest du deinen Pi mit einem KI-Assistenten. Danach kannst du im Chat einfach fragen:
- „Wie geht es meinem Pi?“
- „Warum ist der Speicher so voll?“
- „Welcher Docker-Container macht Probleme?“
- „Was steht in den Logs von Pi-hole?“

Die KI kann den Pi **nur ansehen**, aber nichts installieren, löschen oder neu starten.

## So funktioniert es
PiCommand installiert auf dem Pi einen kleinen Dienst, einen sogenannten MCP-Server. MCP (Model Context Protocol) ist ein offener Standard, den viele KI-Programme verstehen. Der Dienst bietet der KI Werkzeuge an: Status, Gesundheitscheck, Dienste, Logs, Docker, Speicher, Netzwerk, Prozesse und Updates.

## Einrichten
1. In [KI-Zugang](action:ai) auf **KI-Zugang einrichten** tippen
2. Wählen, wie die KI den Pi erreicht:
   - **Aus dem Internet (Tailscale Funnel)** – nötig für Claude und ChatGPT, weil diese den Pi von ihren eigenen Servern aus aufrufen. Dafür muss [Tailscale](action:tailscale) auf dem Pi eingerichtet sein. Beim ersten Mal zeigt Tailscale einen Link, über den du „Funnel“ einmalig freigibst.
   - **Nur im Heimnetz** – für lokale KI, Gemini CLI und Programmier-Tools im selben Netz. Der Pi ist dann nicht aus dem Internet erreichbar.
3. Danach auf den Knopf deiner KI tippen. Dort steht Schritt für Schritt, wo du die Adresse einträgst, mit Kopier-Knopf.

## Welche KI geht?
- **Claude** – Browser, Desktop und Handy-App (eigener Konnektor)
- **ChatGPT** – laut OpenAI derzeit nur mit Business, Enterprise oder Edu im Browser
- **Gemini** – über das Gemini CLI am PC, die Gemini-App selbst kann keine eigenen Server einbinden
- **Lokale KI** – LM Studio oder Open WebUI, alles bleibt bei dir zu Hause. Das Modell muss Werkzeuge (Tool-Calling) können.
- **Programmier-Tools** – Claude Code, Cursor, VS Code

## Sicherheit
- Die Adresse enthält einen **geheimen Schlüssel**. Behandle sie wie ein Passwort und gib sie nicht weiter.
- **Neuer Schlüssel** macht die alte Adresse sofort ungültig.
- **Ausschalten** stoppt den Zugang sofort, **Entfernen** löscht alles vom Pi.
- Unter „Was die KI zuletzt abgefragt hat“ siehst du jede Abfrage mit Uhrzeit.
- Der Dienst läuft mit den Rechten deines Benutzers, nicht als root.

Hinweis: Was die KI abfragt (z. B. Logs), wird an den Anbieter der KI übertragen. Wer das nicht möchte, nimmt eine lokale KI im Heimnetz.
