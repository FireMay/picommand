#!/usr/bin/env python3
# PiCommand-Skript 2 (Nummer bei jeder Änderung erhöhen)
"""PiCommand KI-Zugang: MCP-Server (Model Context Protocol) fuer den Raspberry Pi.

Wird von der App PiCommand eingerichtet. Nur Python-Standardbibliothek.
Transport: "Streamable HTTP" (JSON-RPC per POST), Antworten als JSON.
Zugang nur mit dem geheimen Schluessel: entweder in der Adresse (/<schluessel>/mcp)
oder als Kopfzeile "Authorization: Bearer <schluessel>" an /mcp.
Stufe 1: ausschliesslich lesende Werkzeuge - am Pi wird nichts veraendert.
"""
import hmac, json, os, re, subprocess, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

VERSION = "1.0"
CONF_DIR = os.path.expanduser("~/.picommand-mcp")
CONF_FILE = os.path.join(CONF_DIR, "config.json")
LOG_FILE = os.path.join(CONF_DIR, "access.log")
PROTOCOLS = ["2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05"]
NAME_RE = re.compile(r"^[A-Za-z0-9@._:+-]{1,120}$")
_log_lock = threading.Lock()


def load_conf():
    with open(CONF_FILE) as f:
        c = json.load(f)
    c.setdefault("bind", "127.0.0.1")
    c.setdefault("port", 8765)
    return c


def run(cmd, timeout=20):
    """Fuehrt einen Befehl ohne Shell aus und liefert die Ausgabe (stdout+stderr)."""
    env = dict(os.environ, LC_ALL="C", PATH=os.environ.get("PATH", "") + ":/usr/sbin:/sbin")
    try:
        r = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout, env=env)
        return (r.stdout + (r.stderr if r.returncode else "")).strip()
    except FileNotFoundError:
        return f"(Programm nicht vorhanden: {cmd[0]})"
    except subprocess.TimeoutExpired:
        return "(Zeitueberschreitung)"


def read(path, default=""):
    try:
        with open(path) as f:
            return f.read().replace("\x00", "").strip()
    except Exception:
        return default


def has(prog):
    return any(os.access(os.path.join(p, prog), os.X_OK)
               for p in (os.environ.get("PATH", "") + ":/usr/sbin:/sbin").split(":") if p)


def cpu_percent():
    def snap():
        v = list(map(int, read("/proc/stat").splitlines()[0].split()[1:]))
        return sum(v), v[3] + (v[4] if len(v) > 4 else 0)
    t1, i1 = snap(); time.sleep(0.5); t2, i2 = snap()
    return round(100 * (1 - (i2 - i1) / max(1, t2 - t1)), 1)


def throttled_text():
    if not has("vcgencmd"):
        return "unbekannt (vcgencmd fehlt)"
    raw = run(["vcgencmd", "get_throttled"]).split("=")[-1]
    try:
        v = int(raw, 16)
    except ValueError:
        return raw
    if v == 0:
        return "OK - keine Unterspannung oder Drosselung"
    now = [t for b, t in [(0x1, "Unterspannung"), (0x2, "Takt begrenzt"), (0x4, "gedrosselt"), (0x8, "Temperaturgrenze")] if v & b]
    past = [t for b, t in [(0x10000, "Unterspannung"), (0x20000, "Takt begrenzt"), (0x40000, "gedrosselt"), (0x80000, "Temperaturgrenze")] if v & b]
    parts = []
    if now: parts.append("JETZT: " + ", ".join(now))
    if past: parts.append("seit dem Start aufgetreten: " + ", ".join(past))
    return f"{raw} ({'; '.join(parts)})"


def meminfo():
    m = {}
    for l in read("/proc/meminfo").splitlines():
        k, _, v = l.partition(":")
        m[k] = int(v.split()[0]) if v.split() else 0
    return m


# ---------- Werkzeuge ----------

def t_status(a):
    m = meminfo()
    total, avail = m.get("MemTotal", 0), m.get("MemAvailable", 0)
    st = os.statvfs("/")
    dt, df = st.f_blocks * st.f_frsize, st.f_bavail * st.f_frsize
    temp = read("/sys/class/thermal/thermal_zone0/temp")
    up = float(read("/proc/uptime", "0").split()[0])
    osname = next((l.split("=", 1)[1].strip('"') for l in read("/etc/os-release").splitlines() if l.startswith("PRETTY_NAME=")), "?")
    lines = [
        f"Modell: {read('/proc/device-tree/model', 'unbekannt')}",
        f"Hostname: {os.uname().nodename}",
        f"System: {osname} (Kernel {os.uname().release}, {os.uname().machine})",
        f"Laufzeit: {int(up // 86400)} Tage {int(up % 86400 // 3600)} Std {int(up % 3600 // 60)} Min",
        f"CPU-Auslastung: {cpu_percent()} % bei {os.cpu_count()} Kernen, Last (1/5/15 Min): {read('/proc/loadavg').split()[:3]}",
        f"Temperatur: {int(temp) / 1000:.1f} °C" if temp.lstrip('-').isdigit() else "Temperatur: nicht verfuegbar",
        f"Stromversorgung: {throttled_text()}",
        f"Arbeitsspeicher: {(total - avail) // 1024} MB von {total // 1024} MB belegt ({100 * (total - avail) // max(1, total)} %)",
        f"Swap: {(m.get('SwapTotal', 0) - m.get('SwapFree', 0)) // 1024} MB von {m.get('SwapTotal', 0) // 1024} MB",
        f"Speicher /: {(dt - df) / 1e9:.1f} GB von {dt / 1e9:.1f} GB belegt ({100 * (dt - df) // max(1, dt)} %)",
    ]
    if os.path.exists("/var/run/reboot-required"):
        lines.append("Hinweis: Ein Neustart ist erforderlich (nach Updates).")
    return "\n".join(lines)


def t_health(a):
    out = []
    thr = throttled_text()
    out.append(("OK" if thr.startswith("OK") or thr.startswith("unbekannt") else "PROBLEM") + " Stromversorgung: " + thr)
    temp = read("/sys/class/thermal/thermal_zone0/temp")
    if temp.lstrip('-').isdigit():
        c = int(temp) / 1000
        out.append(("OK" if c < 70 else "WARNUNG" if c < 80 else "PROBLEM") + f" Temperatur: {c:.1f} °C")
    st = os.statvfs("/")
    pct = 100 * (st.f_blocks - st.f_bavail) // max(1, st.f_blocks)
    out.append(("OK" if pct < 85 else "WARNUNG" if pct < 95 else "PROBLEM") + f" Speicher /: {pct} % belegt")
    m = meminfo()
    free = 100 * m.get("MemAvailable", 0) // max(1, m.get("MemTotal", 1))
    out.append(("OK" if free > 10 else "WARNUNG") + f" Arbeitsspeicher: {free} % frei")
    failed = run(["systemctl", "--failed", "--no-legend", "--plain", "--no-pager"])
    names = [l.split()[0] for l in failed.splitlines() if l.strip()]
    out.append(("OK Alle Dienste laufen" if not names else "PROBLEM Abgestuerzte Dienste: " + ", ".join(names)))
    upd = run(["apt", "list", "--upgradable"], 30)
    n = len([l for l in upd.splitlines() if "/" in l and "upgradable" in l])
    out.append(("OK System ist aktuell" if n == 0 else f"HINWEIS {n} Updates verfuegbar") + " (Stand der letzten Paketliste)")
    if os.path.exists("/var/run/reboot-required"):
        out.append("HINWEIS Neustart erforderlich")
    errs = run(["journalctl", "-p", "err", "-b", "--no-pager", "-q", "-n", "5", "-o", "short"])
    if errs and not errs.startswith("("):
        out.append("Letzte Fehlermeldungen im Systemprotokoll:\n" + errs)
    return "\n".join(out)


def t_services(a):
    flt = str(a.get("filter", "")).lower()
    failed = run(["systemctl", "--failed", "--no-legend", "--plain", "--no-pager"])
    running = run(["systemctl", "list-units", "--type=service", "--state=running", "--no-legend", "--plain", "--no-pager"])
    rows = [" ".join(l.split()[:1] + l.split()[4:]) for l in running.splitlines() if l.strip()]
    if flt:
        rows = [r for r in rows if flt in r.lower()]
    return ("Abgestuerzt:\n" + (failed or "keine")) + f"\n\nLaufende Dienste ({len(rows)}):\n" + "\n".join(rows[:150])


def t_service_status(a):
    name = str(a.get("name", ""))
    if not NAME_RE.match(name):
        return "Ungueltiger Dienstname."
    return run(["systemctl", "status", "--no-pager", "-n", "25", name])


def t_logs(a):
    lines = max(1, min(int(a.get("lines", 50) or 50), 300))
    cmd = ["journalctl", "--no-pager", "-q", "-n", str(lines), "-o", "short-iso"]
    svc = str(a.get("service", "") or "")
    if svc:
        if not NAME_RE.match(svc):
            return "Ungueltiger Dienstname."
        cmd += ["-u", svc]
    pr = str(a.get("priority", "") or "")
    if pr in ("emerg", "alert", "crit", "err", "warning", "notice", "info", "debug"):
        cmd += ["-p", pr]
    if a.get("since_boot"):
        cmd += ["-b"]
    return run(cmd, 30) or "(keine Eintraege)"


def docker_cmd():
    if not has("docker"):
        return None
    return ["docker"]  # Benutzer muss in der Gruppe "docker" sein (richtet PiCommand bei der Docker-Installation ein)


def t_docker(a):
    d = docker_cmd()
    if not d:
        return "Docker ist auf diesem Pi nicht installiert."
    return run(d + ["ps", "-a", "--format", "{{.Names}} | {{.Image}} | {{.Status}} | {{.Ports}}"]) or "Keine Container vorhanden."


def t_docker_logs(a):
    d = docker_cmd()
    if not d:
        return "Docker ist auf diesem Pi nicht installiert."
    name = str(a.get("container", ""))
    if not NAME_RE.match(name):
        return "Ungueltiger Containername."
    lines = max(1, min(int(a.get("lines", 50) or 50), 300))
    return run(d + ["logs", "--tail", str(lines), "--timestamps", name], 30)


def t_disks(a):
    return run(["df", "-h", "-x", "tmpfs", "-x", "devtmpfs"]) + "\n\n" + run(["lsblk", "-o", "NAME,SIZE,TYPE,FSTYPE,MOUNTPOINT"])


def t_network(a):
    out = ["Adressen:\n" + run(["ip", "-br", "addr"]), "Standard-Route:\n" + run(["ip", "route", "show", "default"])]
    w = read("/proc/net/wireless")
    if w.count("\n") >= 2:
        out.append("WLAN:\n" + w)
    out.append("Offene Ports (lauschend):\n" + run(["ss", "-tuln"]))
    return "\n\n".join(out)


def t_processes(a):
    key = "-%mem" if str(a.get("sort", "cpu")) == "mem" else "-%cpu"
    limit = max(1, min(int(a.get("limit", 10) or 10), 50))
    out = run(["ps", "-eo", "pid,user,%cpu,%mem,etime,comm", "--sort", key])
    return "\n".join(out.splitlines()[:limit + 1])


def t_updates(a):
    out = run(["apt", "list", "--upgradable"], 30)
    rows = [l for l in out.splitlines() if "/" in l]
    return (f"{len(rows)} Updates verfuegbar (Stand der letzten Paketliste):\n" + "\n".join(rows[:100])) if rows else "Keine Updates verfuegbar (Stand der letzten Paketliste)."


S = {"type": "object", "properties": {}, "additionalProperties": False}
TOOLS = [
    ("pi_status", "Uebersicht des Raspberry Pi: Modell, System, Laufzeit, CPU, Temperatur, Stromversorgung/Unterspannung, RAM, Swap, Speicher.", S, t_status),
    ("health_check", "Gesundheitscheck wie der Pi-Doktor: Stromversorgung, Temperatur, Speicher, RAM, abgestuerzte Dienste, Updates, Neustart noetig, letzte Fehler.", S, t_health),
    ("list_services", "Listet abgestuerzte und laufende systemd-Dienste.", {"type": "object", "properties": {"filter": {"type": "string", "description": "Optionaler Suchtext"}}}, t_services),
    ("service_status", "Status und letzte Protokollzeilen eines systemd-Dienstes.", {"type": "object", "properties": {"name": {"type": "string", "description": "Dienstname, z. B. ssh oder docker"}}, "required": ["name"]}, t_service_status),
    ("read_logs", "Liest das Systemprotokoll (journalctl), optional fuer einen Dienst und ab einer Prioritaet.", {"type": "object", "properties": {
        "service": {"type": "string"}, "lines": {"type": "integer", "minimum": 1, "maximum": 300},
        "priority": {"type": "string", "enum": ["emerg", "alert", "crit", "err", "warning", "notice", "info", "debug"]},
        "since_boot": {"type": "boolean"}}}, t_logs),
    ("docker_containers", "Listet alle Docker-Container mit Image, Zustand und Ports.", S, t_docker),
    ("docker_logs", "Letzte Protokollzeilen eines Docker-Containers.", {"type": "object", "properties": {"container": {"type": "string"}, "lines": {"type": "integer", "minimum": 1, "maximum": 300}}, "required": ["container"]}, t_docker_logs),
    ("disk_usage", "Belegung aller Laufwerke und Partitionen.", S, t_disks),
    ("network_info", "Netzwerkadressen, Route, WLAN-Signal und lauschende Ports.", S, t_network),
    ("top_processes", "Die Prozesse mit der hoechsten CPU- oder RAM-Nutzung.", {"type": "object", "properties": {"sort": {"type": "string", "enum": ["cpu", "mem"]}, "limit": {"type": "integer", "minimum": 1, "maximum": 50}}}, t_processes),
    ("pending_updates", "Verfuegbare Paket-Updates (ohne etwas zu installieren).", S, t_updates),
]
TOOL_MAP = {t[0]: t[3] for t in TOOLS}


def log_access(client, tool, args, ok):
    try:
        with _log_lock:
            if os.path.exists(LOG_FILE) and os.path.getsize(LOG_FILE) > 400_000:
                with open(LOG_FILE) as f:
                    keep = f.readlines()[-1000:]
                with open(LOG_FILE, "w") as f:
                    f.writelines(keep)
            with open(LOG_FILE, "a") as f:
                f.write(json.dumps({"t": int(time.time()), "client": client, "tool": tool, "args": args, "ok": ok}, ensure_ascii=False) + "\n")
    except Exception:
        pass


def handle_rpc(msg, client):
    mid = msg.get("id")
    method = msg.get("method", "")
    params = msg.get("params") or {}
    if mid is None:  # Benachrichtigung (z. B. notifications/initialized)
        return None
    def ok(result): return {"jsonrpc": "2.0", "id": mid, "result": result}
    def err(code, text): return {"jsonrpc": "2.0", "id": mid, "error": {"code": code, "message": text}}
    if method == "initialize":
        want = params.get("protocolVersion", PROTOCOLS[0])
        return ok({
            "protocolVersion": want if want in PROTOCOLS else PROTOCOLS[0],
            "capabilities": {"tools": {"listChanged": False}},
            "serverInfo": {"name": "picommand-pi", "title": f"PiCommand – {os.uname().nodename}", "version": VERSION},
            "instructions": "Werkzeuge zum Lesen des Zustands eines Raspberry Pi (Status, Gesundheit, Dienste, Logs, Docker, "
                            "Speicher, Netzwerk, Prozesse, Updates). Sie veraendern nichts am Pi.",
        })
    if method == "ping":
        return ok({})
    if method == "tools/list":
        return ok({"tools": [{"name": n, "description": d, "inputSchema": s,
                              "annotations": {"readOnlyHint": True, "destructiveHint": False, "openWorldHint": False}}
                             for n, d, s, _ in TOOLS]})
    if method == "tools/call":
        name = params.get("name", "")
        args = params.get("arguments") or {}
        fn = TOOL_MAP.get(name)
        if not fn:
            return err(-32602, f"Unbekanntes Werkzeug: {name}")
        try:
            text = fn(args)
            log_access(client, name, args, True)
            return ok({"content": [{"type": "text", "text": text[:60000]}], "isError": False})
        except Exception as e:
            log_access(client, name, args, False)
            return ok({"content": [{"type": "text", "text": f"Fehler: {e}"}], "isError": True})
    if method in ("resources/list", "prompts/list"):
        return ok({method.split("/")[0]: []})
    return err(-32601, f"Methode nicht unterstuetzt: {method}")


class Handler(BaseHTTPRequestHandler):
    server_version = "PiCommandMCP/" + VERSION
    protocol_version = "HTTP/1.1"

    def log_message(self, *a):
        pass

    def authorized(self):
        secret = self.server.conf["secret"]
        path = self.path.split("?")[0].rstrip("/")
        def same(a, b):  # gleich lange Laufzeit, verrät nichts über den Schlüssel
            return hmac.compare_digest(a.encode("utf-8", "replace"), b.encode())
        if same(path, f"/{secret}/mcp") or same(path, f"/{secret}"):
            return True
        auth = self.headers.get("Authorization", "")
        return path in ("/mcp", "") and same(auth, f"Bearer {secret}")

    def send(self, code, body=None, extra=None):
        data = json.dumps(body, ensure_ascii=False).encode() if body is not None else b""
        self.send_response(code)
        if body is not None:
            self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        if data:
            self.wfile.write(data)

    def client(self):
        return self.headers.get("X-Forwarded-For", self.client_address[0]).split(",")[0].strip()

    def do_POST(self):
        if not self.authorized():
            time.sleep(1)  # bremst Rate-Versuche
            return self.send(404, {"error": "not found"})
        try:
            n = int(self.headers.get("Content-Length", "0"))
            if n > 1_000_000:
                return self.send(413, {"error": "too large"})
            msg = json.loads(self.rfile.read(n) or b"{}")
        except Exception:
            return self.send(400, {"jsonrpc": "2.0", "id": None, "error": {"code": -32700, "message": "Parse error"}})
        if isinstance(msg, list):
            res = [r for r in (handle_rpc(m, self.client()) for m in msg) if r is not None]
            return self.send(200, res) if res else self.send(202)
        res = handle_rpc(msg, self.client())
        return self.send(202) if res is None else self.send(200, res)

    def do_GET(self):
        if not self.authorized():
            time.sleep(1)
            return self.send(404, {"error": "not found"})
        # Kein Server-Stream: laut Spezifikation 405
        self.send(405, {"error": "use POST"}, {"Allow": "POST"})

    def do_DELETE(self):
        self.send(405 if self.authorized() else 404, {"error": "not supported"})


def main():
    conf = load_conf()
    if len(conf.get("secret", "")) < 16:
        sys.exit("Kein gueltiger Schluessel in " + CONF_FILE)
    srv = ThreadingHTTPServer((conf["bind"], int(conf["port"])), Handler)
    srv.conf = conf
    srv.daemon_threads = True
    print(f"PiCommand MCP {VERSION} lauscht auf {conf['bind']}:{conf['port']}", flush=True)
    srv.serve_forever()


if __name__ == "__main__":
    main()
