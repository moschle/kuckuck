#!/usr/bin/env python3
"""Nachgestellte WLAN-Anmeldeseite zum Pruefen der App „anmeldung“ im Emulator.

  python3 tools/portal/portal.py [klick|haken|konto]      (Port 8099)
  adb shell settings put global captive_portal_http_url  http://10.0.2.2:8099/generate_204
  adb shell settings put global captive_portal_use_https 0
  adb shell svc wifi disable; adb shell svc wifi enable

klick  eine Seite, die erst JavaScript aufbaut, mit einem Knopf und einem Satz zu den AGB (wie in Zuegen)
haken  Knopf gesperrt, bis der Haken gesetzt ist; Haken und Knopf sind selbst gestaltet; dazu eine Cookie-Leiste und eine Sprachwahl
konto  Nummer und Passwort (test / test)
http://localhost:8099/aus meldet wieder ab, /aus?konto wechselt dabei die Seite. Zurueck: beide Einstellungen mit „settings delete global …“ loeschen.
"""
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs

ART = sys.argv[1] if len(sys.argv) > 1 else 'klick'
offen = False
KOPF = '<!doctype html><html lang=de><meta charset=utf-8><meta name=viewport content="width=device-width">'
STIL = '<style>body{font:16px sans-serif;margin:16px}button,.b{background:#a00;color:#fff;border:0;padding:12px;cursor:pointer}</style>'
SEITEN = {
    'klick': KOPF + STIL + '''<title>WLAN im Zug</title><div id=app></div><script>
setTimeout(function(){document.getElementById('app').innerHTML='<h1>Willkommen an Bord</h1><p>Mit dem Klick auf den Knopf akzeptieren Sie die Allgemeinen Geschäftsbedingungen (AGB).</p><button id=k>Jetzt kostenlos surfen</button><p><a href="/agb">AGB</a> <a href="/impressum">Impressum</a></p>';
document.getElementById('k').onclick=function(){var x=new XMLHttpRequest();x.open('POST','/logon');x.setRequestHeader('Content-Type','application/json');x.onload=function(){document.getElementById('app').innerHTML='<h1>Sie sind online</h1>'};x.send('{}')}},1200)</script>''',
    'haken': KOPF + STIL + '''<title>Gast-WLAN</title><style>#a{position:absolute;opacity:0}</style><h1>Gast-WLAN</h1>
<div id=c>Wir verwenden Cookies. <div class=b onclick="document.getElementById('c').remove()">Nur notwendige</div></div>
<form method=post action=/logon><select name=s><option>Deutsch<option>English<option>Français</select>
<p><input type=checkbox id=a onchange="document.getElementById('k').disabled=!this.checked"><label for=a>Ich akzeptiere die <a href=/agb>Nutzungsbedingungen</a></label></p>
<button id=k disabled>Verbinden</button></form>''',
    'konto': KOPF + STIL + '''<title>Bibliothek</title><h1>Bibliothek</h1>%s<form method=post action=/logon>
<p><label>Ausweisnummer <input name=u></label><p><label>Passwort <input name=p type=password></label>
<p><input type=submit value=Anmelden></form><p><a href=/agb>Benutzungsordnung</a>''',
}


class H(BaseHTTPRequestHandler):
    def log_message(self, f, *a):
        print(self.command, self.path, flush=True)

    def gib(self, code, text='', **kopf):
        b = text.encode()
        self.send_response(code)
        for k, v in kopf.items():
            self.send_header(k, v)
        if text:
            self.send_header('Content-Type', 'text/html; charset=utf-8')
        if code != 204:
            self.send_header('Content-Length', str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def do_GET(self):
        global offen, ART
        if self.path == '/generate_204':
            return self.gib(204) if offen else self.gib(302, Location='http://' + self.headers['Host'] + '/anmelden')
        if self.path.startswith('/aus'):
            offen = False
            if self.path[5:] in SEITEN:
                ART = self.path[5:]
            return self.gib(200, 'abgemeldet')
        if self.path in ('/agb', '/impressum'):
            return self.gib(200, KOPF + STIL + '<h1>' + self.path[1:].upper() + '</h1>' + '<p>Dies ist ein nachgestellter Text zum Prüfen. Er ist lang genug zum Blättern. ' * 12)
        self.gib(200, SEITEN[ART].replace('%s', ''))

    def do_POST(self):
        global offen
        d = self.rfile.read(int(self.headers.get('Content-Length') or 0)).decode()
        if ART == 'konto':
            q = parse_qs(d)
            if q.get('u') != ['test'] or q.get('p') != ['test']:
                return self.gib(200, SEITEN[ART].replace('%s', '<p>Nummer oder Passwort falsch.</p>'))
        offen = True
        self.gib(200, KOPF + STIL + '<h1>Sie sind online</h1>')


ThreadingHTTPServer(('', 8099), H).serve_forever()
