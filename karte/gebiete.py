#!/usr/bin/env python3
"""Schreibt assets/gebiete.txt: alle Kartendateien von OpenAndroMaps mit Groesse und Rechteck.

Je Datei werden nur die ersten 64 KB geholt (der Kopf der Karte steht vorn im ZIP), nie die ganze Karte.
Zeile: Pfad ohne .zip <Tab> Bytes im ZIP <Tab> Bytes entpackt <Tab> Sued West Nord Ost (Grad)
Aufruf: python3 karte/gebiete.py
"""
import concurrent.futures, os, re, struct, sys, time, urllib.parse, urllib.request, zlib

BASIS = "https://ftp.gwdg.de/pub/misc/openstreetmap/openandromaps/mapsV5/"
ORDNER = ["germany", "europe", "africa", "asia", "canada", "china", "oceania", "russia", "southamerica", "usa"]
UA = {"User-Agent": "MP02Rebirth/0.2"}


def hole(u, bereich=None):
    k = dict(UA)
    if bereich:
        k["Range"] = "bytes=0-%d" % (bereich - 1)
    for versuch in range(3):
        try:
            with urllib.request.urlopen(urllib.request.Request(u, headers=k), timeout=30) as r:
                return r.read(bereich) if bereich else r.read(), r.headers
        except OSError:
            if versuch == 2:
                raise
            time.sleep(2)


def kopf(pfad):
    d, h = hole(BASIS + urllib.parse.quote(pfad), 65536)
    gross = int(h["Content-Range"].split("/")[1])
    if d[:4] != b"PK\x03\x04":
        raise ValueError("kein ZIP")
    art, = struct.unpack("<H", d[8:10])
    n, e = struct.unpack("<HH", d[26:30])
    roh = d[30 + n + e:]
    k = zlib.decompressobj(-15).decompress(roh, 200) if art == 8 else roh[:200]
    if k[:20] != b"mapsforge binary OSM":
        raise ValueError("keine Mapsforge-Karte")
    entpackt, _, s, w, no, o = struct.unpack(">qqiiii", k[28:60])
    return "%s\t%d\t%d\t%.3f %.3f %.3f %.3f" % (pfad[:-4], gross, entpackt, s / 1e6, w / 1e6, no / 1e6, o / 1e6)


def main():
    pfade = []
    for o in ORDNER:
        t = hole(BASIS + o + "/")[0].decode("utf-8", "replace")
        pfade += [o + "/" + urllib.parse.unquote(x) for x in sorted(set(re.findall(r'href="([^"?/]+\.zip)"', t)))]
    zeilen, fehler = [], 0
    with concurrent.futures.ThreadPoolExecutor(4) as p:
        for pfad, f in [(x, p.submit(kopf, x)) for x in pfade]:
            try:
                zeilen.append(f.result())
            except Exception as e:  # noqa: BLE001 - eine kaputte Datei soll die Liste nicht verhindern
                fehler += 1
                print("uebersprungen:", pfad, e, file=sys.stderr)
    if len(zeilen) < 50:
        sys.exit("nur %d Karten gefunden, Liste bleibt" % len(zeilen))
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets", "gebiete.txt"), "w") as f:
        f.write("\n".join(zeilen) + "\n")
    print(len(zeilen), "Karten,", fehler, "uebersprungen")


main()
