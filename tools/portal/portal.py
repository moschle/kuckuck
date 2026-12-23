#!/usr/bin/env python3
"""Nachgestellte WLAN-Anmeldeseite zum Pruefen der App „anmeldung“ im Emulator.

  python3 tools/portal/portal.py [klick|haken|konto|schieb|link|zert]      (Port 8099, dazu 8098 mit ungueltigem Zertifikat)
  adb shell settings put global captive_portal_http_url  http://10.0.2.2:8099/generate_204
  adb shell settings put global captive_portal_use_https 0
  adb shell svc wifi disable; adb shell svc wifi enable

klick  eine Seite, die erst JavaScript aufbaut, mit einem Knopf und einem Satz zu den AGB (wie in Zuegen)
haken  Knopf gesperrt, bis der Haken gesetzt ist; Haken und Knopf sind selbst gestaltet; dazu eine Cookie-Leiste und eine Sprachwahl
konto  Nummer und Passwort (test / test)
schieb wie konto; http://localhost:8099/los/ein setzt vor die Felder ein weiteres Feld und einen Knopf, /los/um beschriftet den Knopf um
zert   wie konto, aber schon die Anmeldeseite hat das ungueltige Zertifikat
link   statt eines Knopfs nur ein Link „Verbinden“, dazu ein Link auf eine Seite mit ungueltigem Zertifikat
http://localhost:8099/aus meldet wieder ab, /aus?konto wechselt dabei die Seite. Zurueck: beide Einstellungen mit „settings delete global …“ loeschen.
"""
import os
import ssl
import subprocess
import sys
import tempfile
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs

ART = sys.argv[1] if len(sys.argv) > 1 else 'klick'
offen = False
los = ''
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
    'schieb': KOPF + STIL + '''<title>Bibliothek</title><h1>Bibliothek</h1>%s<form method=post action=/logon><div id=v></div>
<p><label>Ausweisnummer <input name=u></label><p><label>Passwort <input name=p type=password></label>
<p><input type=submit value=Anmelden></form><p><button id=k type=button onclick="new Image().src='/gedrueckt/'+encodeURIComponent(this.textContent)">Hilfe holen</button>
<script>var war='';setInterval(function(){var x=new XMLHttpRequest();x.open('GET','/stand');x.onload=function(){var s=x.responseText;if(s==war)return;war=s;
if(s=='ein')document.getElementById('v').innerHTML='<p><label>Gutschein <input name=g></label><p><button type=button>Einlösen</button>';
if(s=='um')document.getElementById('k').textContent='Kostenpflichtig buchen'};x.send()},300)</script>''',
    'link': KOPF + STIL + '''<title>Hotel</title><h1>Hotel</h1><p>Mit der Nutzung gelten unsere Nutzungsbedingungen.</p>
<p><a href=/frei>Verbinden</a><p><a href=/agb>Nutzungsbedingungen</a> <a href=/impressum>Impressum</a> <a href=https://10.0.2.2:8098/>Partnerseite</a>''',
}
SEITEN['zert'] = SEITEN['konto']


class H(BaseHTTPRequestHandler):
    def log_message(self, f, *a):
        if self.path not in ('/stand', '/generate_204'):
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
        global offen, ART, los
        if self.path == '/generate_204':
            return self.gib(204) if offen else self.gib(302, Location='https://10.0.2.2:8098/' if ART == 'zert' else 'http://' + self.headers['Host'] + '/anmelden')
        if self.path.startswith('/aus'):
            offen, los = False, ''
            if self.path[5:] in SEITEN:
                ART = self.path[5:]
            return self.gib(200, 'abgemeldet')
        if self.path.startswith('/los/'):
            los = self.path[5:]
        if self.path == '/stand' or self.path.startswith(('/los/', '/gedrueckt/')):
            return self.gib(200, los or '-')
        if self.path == '/frei':
            offen = True
            return self.gib(200, KOPF + STIL + '<h1>Sie sind online</h1>')
        if self.path in ('/agb', '/impressum'):
            return self.gib(200, KOPF + STIL + '<h1>' + self.path[1:].upper() + '</h1>' + '<p>Dies ist ein nachgestellter Text zum Prüfen. Er ist lang genug zum Blättern. ' * 12)
        self.gib(200, SEITEN[ART].replace('%s', ''))

    def do_POST(self):
        global offen
        d = self.rfile.read(int(self.headers.get('Content-Length') or 0)).decode()
        if ART in ('konto', 'schieb', 'zert'):
            q = parse_qs(d)
            print({k: q[k] for k in q}, flush=True)   # nur die Testwerte
            if q.get('u') != ['test'] or q.get('p') != ['test']:
                return self.gib(200, SEITEN[ART].replace('%s', '<p>Nummer oder Passwort falsch.</p>'))
        offen = True
        self.gib(200, KOPF + STIL + '<h1>Sie sind online</h1>')


with tempfile.TemporaryDirectory() as o:
    k, z = os.path.join(o, 'k'), os.path.join(o, 'z')
    subprocess.run(['openssl', 'req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-keyout', k, '-out', z, '-days', '2', '-subj', '/CN=falsch'], check=True, stderr=subprocess.DEVNULL)
    c = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    c.load_cert_chain(z, k)
s = ThreadingHTTPServer(('', 8098), H)
s.socket = c.wrap_socket(s.socket, server_side=True)
threading.Thread(target=s.serve_forever, daemon=True).start()
ThreadingHTTPServer(('', 8099), H).serve_forever()
