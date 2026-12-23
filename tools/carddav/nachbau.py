#!/usr/bin/env python3
"""Kleiner CardDAV-Server, der sich wie iCloud verhaelt (nur zum Testen, keine echten Daten)."""

import argparse
import base64
import os
import re
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, quote, unquote, urlsplit
from xml.etree import ElementTree as ET
from xml.sax.saxutils import escape

NUTZER = "test@example.com"
PASSWORT = "test-test-test-test"

PRINZIPAL = "/1234/principal/"
HEIM = "/1234/carddavhome/"
BUCH = HEIM + "card/"

DAV = "DAV:"
CARD = "urn:ietf:params:xml:ns:carddav"
CS = "http://calendarserver.org/ns/"


class Bestand:
    """Karten im Ordner samt ETag und ctag. Zugriff nur unter der globalen Sperre."""

    def __init__(self, ordner):
        self.ordner = os.path.abspath(ordner)
        os.makedirs(self.ordner, exist_ok=True)
        self.protokoll = os.path.join(os.path.dirname(self.ordner), "protokoll.txt")
        self.karten = {}  # name (mit .vcf) -> (etag, groesse, mtime_ns)
        self.zaehler = 0
        self.ctag = 0
        self.abgleichen()

    def pfad(self, name):
        return os.path.join(self.ordner, name)

    def neuer_etag(self):
        self.zaehler += 1
        return '"C=%d@U=test"' % self.zaehler

    def abgleichen(self):
        """Aenderungen von aussen erkennen (Groesse + mtime_ns)."""
        da = {}
        with os.scandir(self.ordner) as eintraege:
            for e in eintraege:
                if e.name.endswith(".vcf") and e.is_file():
                    st = e.stat()
                    da[e.name] = (st.st_size, st.st_mtime_ns)
        geaendert = False
        for name in list(self.karten):
            if name not in da:
                del self.karten[name]
                geaendert = True
        for name in sorted(da):
            alt = self.karten.get(name)
            if alt is None or alt[1:] != da[name]:
                self.karten[name] = (self.neuer_etag(),) + da[name]
                geaendert = True
        if geaendert:
            self.ctag += 1

    def etag(self, name):
        return self.karten[name][0]

    def ctag_text(self):
        return "ctag-%d" % self.ctag

    def lesen(self, name):
        with open(self.pfad(name), "rb") as f:
            return f.read()

    def schreiben(self, name, daten):
        tmp = self.pfad(name) + ".tmp"
        with open(tmp, "wb") as f:
            f.write(daten)
        os.replace(tmp, self.pfad(name))
        st = os.stat(self.pfad(name))
        self.karten[name] = (self.neuer_etag(), st.st_size, st.st_mtime_ns)
        self.ctag += 1

    def loeschen(self, name):
        os.remove(self.pfad(name))
        del self.karten[name]
        self.ctag += 1


def kartenname(pfad):
    """Dekodierter Dateiname zu einem Kartenpfad, sonst None."""
    pfad = unquote(urlsplit(pfad).path)
    if not pfad.startswith(BUCH):
        return None
    name = pfad[len(BUCH):]
    if (not name or name.startswith(".") or not name.endswith(".vcf")
            or "/" in name or "\\" in name or "\0" in name):
        return None
    return name


def href(name):
    return BUCH + quote(name, safe="")


def antwort(pfad, props):
    return ("<response><href>%s</href><propstat><prop>%s</prop>"
            "<status>HTTP/1.1 200 OK</status></propstat></response>") % (escape(pfad), props)


def fehlt(pfad):
    return "<response><href>%s</href><status>HTTP/1.1 404 Not Found</status></response>" % escape(pfad)


def multistatus(antworten):
    return ('<?xml version="1.0" encoding="UTF-8"?>\n'
            '<multistatus xmlns="DAV:" xmlns:C="%s" xmlns:CS="%s">%s</multistatus>\n'
            % (CARD, CS, "".join(antworten))).encode("utf-8")


def passt_etag(kopf, etag):
    werte = [w.strip() for w in kopf.split(",")]
    return "*" in werte or etag in werte


class Anfrage(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "Nachbau/1.0"
    timeout = 30

    def log_message(self, *args):
        pass

    # --- Ausgabe ---

    def protokollieren(self, code):
        def sauber(t):
            return re.sub(r"[^\x21-\x7e]", "?", t) if t else "-"
        zeile = "%s %s %s %s -> %s\n" % (
            self.command, sauber(self.path), sauber(self.headers.get("Depth")),
            sauber(self.headers.get("If-Match")), code)
        with open(self.server.bestand.protokoll, "a", encoding="utf-8") as f:
            f.write(zeile)

    def senden(self, code, koerper=b"", art=None, koepfe=()):
        # erst sammeln, gesendet wird ausserhalb der Sperre
        self.ergebnis = (code, koerper, art, koepfe)

    def abschicken(self):
        code, koerper, art, koepfe = self.ergebnis
        self.send_response(code)
        for k, w in koepfe:
            self.send_header(k, w)
        if art:
            self.send_header("Content-Type", art)
        if code != 204:
            self.send_header("Content-Length", str(len(koerper)))
        if self.close_connection:
            self.send_header("Connection", "close")
        self.end_headers()
        if self.command != "HEAD" and code != 204:
            self.wfile.write(koerper)

    def xml(self, antworten):
        self.senden(207, multistatus(antworten), "text/xml; charset=utf-8")

    def text(self, code, inhalt):
        self.senden(code, (inhalt + "\n").encode("utf-8"), "text/plain; charset=utf-8")

    # --- Verteiler ---

    def koerper_lesen(self):
        if self.headers.get("Transfer-Encoding", "").lower() == "chunked":
            teile = []
            while True:
                n = int(self.rfile.readline().split(b";")[0].strip(), 16)
                if n == 0:
                    while self.rfile.readline().strip():
                        pass
                    return b"".join(teile)
                teile.append(self.rfile.read(n))
                self.rfile.readline()
        n = int(self.headers.get("Content-Length") or 0)
        if n < 0:
            raise ValueError("Laenge")
        return self.rfile.read(n)

    def angemeldet(self):
        kopf = self.headers.get("Authorization", "")
        soll = "Basic " + base64.b64encode(("%s:%s" % (NUTZER, PASSWORT)).encode()).decode()
        return kopf.strip() == soll

    def bearbeiten(self):
        self.ergebnis = None
        try:
            koerper = self.koerper_lesen()
        except ValueError:
            self.close_connection = True
            self.senden(400)
            self.abschicken()
            return
        teile = urlsplit(self.path)
        with self.server.sperre:
            bestand = self.server.bestand
            bestand.abgleichen()
            if teile.path.startswith("/steuer/"):
                self.steuer(teile)
                code = self.ergebnis[0]
            elif not self.angemeldet():
                self.senden(401, koepfe=[("WWW-Authenticate", 'Basic realm="Nachbau"')])
                code = 401
            else:
                code = self.mit_stoerung(koerper)
            self.protokollieren(code)
        if self.ergebnis is not None:
            self.abschicken()

    do_GET = do_PUT = do_DELETE = do_PROPFIND = do_REPORT = bearbeiten

    def mit_stoerung(self, koerper):
        """DAV-Anfrage ausfuehren, ggf. mit bestellter Stoerung. Liefert Code fuers Protokoll."""
        s = self.server
        f = s.fehler
        if f and f["n"] > 0 and f["methode"] in (None, self.command):
            f["n"] -= 1
            art = f["art"]
            if art == "401":
                self.senden(401, koepfe=[("WWW-Authenticate", 'Basic realm="Nachbau"')])
                return "401 (Fehler)"
            if art == "500":
                self.senden(500)
                return "500 (Fehler)"
            if art == "leer":
                self.xml([])
                return "207 (leer)"
            # abgeschnitten: Anfrage normal ausfuehren, Antwort halbieren
            self.dav(koerper)
            code, inhalt, typ, koepfe = self.ergebnis
            if not inhalt:
                inhalt, typ = multistatus([]), "text/xml; charset=utf-8"
            self.ergebnis = (code if code != 204 else 207, inhalt[:len(inhalt) // 2], typ, koepfe)
            return "%d (abgeschnitten)" % self.ergebnis[0]
        self.dav(koerper)
        if self.command == "PUT" and s.putverlust > 0:
            s.putverlust -= 1
            code = self.ergebnis[0]
            self.ergebnis = None
            self.close_connection = True
            return "%d (ohne Antwort)" % code
        return self.ergebnis[0]

    def dav(self, koerper):
        getattr(self, "dav_" + self.command.lower())(koerper)

    # --- Methoden ---

    def dav_propfind(self, koerper):
        b = self.server.bestand
        pfad = unquote(urlsplit(self.path).path)
        tiefe = self.headers.get("Depth", "1")
        if pfad == "/":
            self.xml([antwort("/", "<current-user-principal><href>%s</href>"
                              "</current-user-principal>" % PRINZIPAL)])
        elif pfad == PRINZIPAL:
            url = "http://localhost:%d%s" % (self.server.server_address[1], HEIM)
            self.xml([antwort(PRINZIPAL, "<C:addressbook-home-set><href>%s</href>"
                              "</C:addressbook-home-set>" % url)])
        elif pfad == HEIM:
            liste = [antwort(HEIM, "<resourcetype><collection/></resourcetype>")]
            if tiefe != "0":
                liste.append(self.buch_antwort())
            self.xml(liste)
        elif pfad == BUCH:
            liste = [self.buch_antwort()]
            if tiefe != "0":
                for name in sorted(b.karten):
                    liste.append(antwort(href(name), "<getetag>%s</getetag>"
                                         "<getcontenttype>text/vcard</getcontenttype>"
                                         % escape(b.etag(name))))
            self.xml(liste)
        else:
            name = kartenname(self.path)
            if name in b.karten:
                self.xml([antwort(href(name), "<getetag>%s</getetag>"
                                  "<getcontenttype>text/vcard</getcontenttype>"
                                  % escape(b.etag(name)))])
            else:
                self.senden(404)

    def buch_antwort(self):
        return antwort(BUCH, "<resourcetype><collection/><C:addressbook/></resourcetype>"
                       "<displayname>card</displayname><CS:getctag>%s</CS:getctag>"
                       % self.server.bestand.ctag_text())

    def dav_report(self, koerper):
        if unquote(urlsplit(self.path).path) != BUCH:
            return self.senden(404)
        try:
            wurzel = ET.fromstring(koerper)
        except ET.ParseError:
            return self.senden(400)
        if wurzel.tag != "{%s}addressbook-multiget" % CARD:
            return self.senden(403)
        b = self.server.bestand
        liste = []
        for h in wurzel.findall("{%s}href" % DAV):
            roh = (h.text or "").strip()
            name = kartenname(roh)
            if name not in b.karten:
                liste.append(fehlt(urlsplit(roh).path))
                continue
            inhalt = escape(b.lesen(name).decode("utf-8", "replace")).replace("\r", "&#13;")
            liste.append(antwort(href(name), "<getetag>%s</getetag>"
                                 "<C:address-data>%s</C:address-data>"
                                 % (escape(b.etag(name)), inhalt)))
        self.xml(liste)

    def dav_get(self, koerper):
        b = self.server.bestand
        name = kartenname(self.path)
        if name not in b.karten:
            return self.senden(404)
        self.senden(200, b.lesen(name), "text/vcard; charset=utf-8", [("ETag", b.etag(name))])

    def dav_put(self, koerper):
        b = self.server.bestand
        name = kartenname(self.path)
        if name is None:
            return self.senden(403)
        da = name in b.karten
        wenn = self.headers.get("If-Match")
        if wenn is not None and not (da and passt_etag(wenn, b.etag(name))):
            return self.senden(412)
        nicht = self.headers.get("If-None-Match")
        if nicht is not None and da and passt_etag(nicht, b.etag(name)):
            return self.senden(412)
        # gefaltete Zeilen zusammenfuegen, Gruppenpraefix (item1.) erlauben
        glatt = re.sub(rb"\r?\n[ \t]", b"", koerper)
        for muster in (rb"BEGIN:VCARD\s*$", rb"END:VCARD\s*$",
                       rb"(?:[\w-]+\.)?FN[:;]", rb"(?:[\w-]+\.)?UID[:;]"):
            if not re.search(rb"(?im)^" + muster, glatt):
                return self.senden(400)
        try:
            b.schreiben(name, koerper)
        except OSError:
            return self.senden(500)
        self.senden(204 if da else 201)  # wie iCloud: kein ETag

    def dav_delete(self, koerper):
        b = self.server.bestand
        name = kartenname(self.path)
        if name not in b.karten:
            return self.senden(404)
        wenn = self.headers.get("If-Match")
        if wenn is not None and not passt_etag(wenn, b.etag(name)):
            return self.senden(412)
        b.loeschen(name)
        self.senden(204)

    # --- Steuerung ---

    def steuer(self, teile):
        if self.command != "GET":
            return self.text(405, "nur GET")
        q = {k: v[0] for k, v in parse_qs(teile.query).items()}
        s = self.server
        try:
            n = int(q.get("n", "1"))
        except ValueError:
            return self.text(400, "n ist keine Zahl")
        if teile.path == "/steuer/fehler":
            art = q.get("art")
            if art not in ("401", "500", "leer", "abgeschnitten"):
                return self.text(400, "unbekannte art")
            methode = q.get("methode", "").upper() or None
            s.fehler = {"art": art, "n": n, "methode": methode}
            self.text(200, "ok fehler art=%s n=%d methode=%s" % (art, n, methode or "alle"))
        elif teile.path == "/steuer/putverlust":
            s.putverlust = n
            self.text(200, "ok putverlust n=%d" % n)
        elif teile.path == "/steuer/neu":
            # abgeglichen wurde schon vor der Anfrage
            self.text(200, "ok karten=%d ctag=%s" % (len(s.bestand.karten), s.bestand.ctag_text()))
        else:
            self.text(404, "unbekannt")


def main():
    p = argparse.ArgumentParser(description="CardDAV-Nachbau fuer Tests (nur 127.0.0.1)")
    p.add_argument("--port", type=int, default=8765)
    p.add_argument("--ordner", required=True)
    a = p.parse_args()
    server = ThreadingHTTPServer(("127.0.0.1", a.port), Anfrage)
    server.daemon_threads = True
    server.sperre = threading.Lock()
    server.bestand = Bestand(a.ordner)
    server.fehler = None
    server.putverlust = 0
    print("Nachbau auf http://127.0.0.1:%d/ Ordner %s" % (server.server_address[1], server.bestand.ordner),
          file=sys.stderr, flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
