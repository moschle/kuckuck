#!/usr/bin/env python3
"""Prueft den Kontakte-Abgleich im Emulator gegen nachbau.py, nur mit erfundenen Kontakten.
Aufruf: probe.py <adb> <emulator-NNNN> <arbeitsordner>   Loescht vorher ALLE Kontakte im Emulator; echte Geraete lehnt es ab.
Erwartet: Kontakte und Kalender von kuckuck sind aufgespielt (-g), der Emulator erlaubt adb root."""
import subprocess, sys, os, re, time, shutil, urllib.request, json, base64, glob
ADB, GER, ORT = sys.argv[1:4]
if not GER.startswith('emulator-'): sys.exit('nur im Emulator')
K, PORT = 'de.schlenstedt.mp02.kontakte', int(os.environ.get('PORT', 8765))
KARTEN = ORT + '/karten'
CON = 'content://com.android.contacts/'
TYP = 'de.schlenstedt.mp02.icloud'
fehler = 0

def adb(*a): return subprocess.run([ADB, '-s', GER, *a], capture_output=True, stdin=subprocess.DEVNULL, timeout=90).stdout.decode('utf-8', 'replace').replace('\r\n', '\n')
def sh(s): return adb('shell', s)
def q(s): return "'" + s.replace("'", "'\\''") + "'"
def pruefe(was, ok, mehr=''):
    global fehler
    if not ok: fehler += 1
    print(('ok      ' if ok else 'FEHLER  ') + was + ('' if ok else '  ' + str(mehr)[:600]), flush=True)

def lies(tab, felder, wo=''):
    t = sh(f"content query --uri {CON}{tab} --projection {':'.join(felder)}" + (f' --where {q(wo)}' if wo else ''))
    return [list(m.groups()) for b in re.split(r'(?m)^Row: \d+ ', t)[1:] for m in [re.match(', '.join(f + '=(.*?)' for f in felder) + r'\n?\Z', b, re.S)]]
def setze(tab, wo, **w): return sh(f"content update --uri {CON}{tab} " + ' '.join(f"--bind {k}:{'i' if isinstance(v, int) else 's'}:{q(str(v))}" for k, v in w.items()) + f' --where {q(wo)}')
def neu(tab, **w): return sh(f"content insert --uri {CON}{tab} " + ' '.join(f"--bind {k}:{'i' if isinstance(v, int) else 's'}:{q(str(v))}" for k, v in w.items()))
def stand():
    t = sh(f'cat /data/data/{K}/shared_prefs/icloud.xml 2>/dev/null')
    d = dict(re.findall(r'<(?:int|long|boolean) name="(\w+)" value="([^"]*)"', t)); d.update(re.findall(r'<string name="(\w+)">(.*?)</string>', t, re.S)); return d
def taste(*k): sh('input keyevent ' + ' '.join(k)); time.sleep(.5)
RUNTER, PUNKT = 'KEYCODE_DPAD_DOWN', 'KEYCODE_DPAD_CENTER'
def seite():
    """Seite oeffnen und warten, bis sie wirklich vorn ist und nichts mehr laeuft: vorher gedrueckte Tasten gehen unter Last verloren."""
    sh(f'am force-stop {K}; am start -W -n {K}/.MainActivity --es seite icloud')
    for _ in range(40):
        if K in sh('dumpsys window | grep mCurrentFocus'): break
        time.sleep(.3)
    time.sleep(1.5)
def waehle(runter=0, ja=False):
    """Zeile auf der Seite iCloud waehlen und auf das Ende des Laufs warten."""
    seite(); vor = protokoll_n()
    for _ in range(runter): taste(RUNTER)
    taste(PUNKT)
    if ja is not False:
        for _ in range(ja): taste(RUNTER)
        taste(PUNKT)
    ruhe(vor)
def protokoll_n(): return len(open(ORT + '/protokoll.txt').readlines()) if os.path.exists(ORT + '/protokoll.txt') else 0
def ruhe(vor):
    n, still = vor, 0
    for _ in range(80):
        time.sleep(.4); m = protokoll_n(); still = still + 1 if m == n and m > vor else 0; n = m
        if still >= 5: return
    print('        (kein Lauf gesehen)')
def lauf(): waehle(zeile_jetzt())
def zeile_jetzt():
    s = stand(); return (int(s.get('fehlt', 0)) > 0) + (int(s.get('weg', 0)) > 0) + len([1 for x in lies('raw_contacts', ['sync4'], f"account_type='{TYP}' AND deleted=0") if x[0] == 'weg' or x[0].startswith('name:')])
def zugriffe(ab): return [z.split()[0] for z in open(ORT + '/protokoll.txt').readlines()[ab:] if z.split()[0] in ('PUT', 'DELETE')]
def steuer(s): return urllib.request.urlopen(f'http://127.0.0.1:{PORT}/steuer/{s}', timeout=5).read()

def hier(name=None):
    """Kontakte im iCloud-Konto: {uid: (roh-id, name, [nummern], dirty)}"""
    d = {x[1]: [x[0], x[2], [], x[3]] for x in lies('raw_contacts', ['_id', 'sourceid', 'display_name', 'dirty'], f"account_type='{TYP}' AND deleted=0")}
    nach = {v[0]: v for v in d.values()}
    for r, n in lies('data', ['raw_contact_id', 'data1'], "mimetype='vnd.android.cursor.item/phone_v2'"):
        if r in nach: nach[r][2].append(n)
    return d
def karte(uid): return open(f'{KARTEN}/{uid}.vcf', newline='', encoding='utf-8').read()
def schreib(uid, t): open(f'{KARTEN}/{uid}.vcf', 'w', newline='', encoding='utf-8').write(t); time.sleep(.02)
def falte(z):
    aus, b = [], b''
    for c in z:
        e = c.encode()
        if len(b) + len(e) > 74: aus.append(b); b = b' '
        b += e
    return b'\r\n'.join(aus + [b]).decode()
def vc(uid, fn, n, *zeilen): schreib(uid, '\r\n'.join(['BEGIN:VCARD', 'VERSION:3.0', 'PRODID:-//Apple Inc.//iCloud Web Address Book 2117B3//EN', 'N:' + n, falte('FN:' + fn), *map(falte, zeilen), 'REV:2025-01-01T00:00:00Z', 'UID:' + uid, 'END:VCARD', '']))

FOTO = base64.b64encode(bytes(range(256)) * 60).decode()
def bestand():
    vc('U-ADA', 'Ada Müller-Lüdenscheidt', 'Müller-Lüdenscheidt;Ada;;Dr.;', 'TEL;type=CELL;type=VOICE;type=pref:+49 170 1000001', 'item1.TEL:+49 341 1000002', 'item1.X-ABLabel:Ferienhaus',
       'item2.URL;type=pref:https://example.org/a\\,b', 'item2.X-ABLabel:_$!<HomePage>!$_', 'EMAIL;type=INTERNET;type=HOME:ada@example.org', 'NOTE:Mag Käse\\, Brot\\; und Tee ☕️ ' + 'ü' * 90,
       'BDAY;X-APPLE-OMIT-YEAR=1604;value=date:1604-05-17', 'ADR;type=HOME;type=pref:;;Beispielweg 1;Leipzig;;04109;Deutschland', 'X-SOCIALPROFILE;type=twitter:https://example.org/ada', 'PHOTO;ENCODING=b;TYPE=JPEG:' + FOTO)
    vc('U-FIRMA', 'Autohaus Beispiel', ';;;;', 'ORG:Autohaus Beispiel;Werkstatt', 'X-ABShowAs:COMPANY', 'TEL;type=WORK;type=VOICE:0341 1000003')
    vc('U-DUP1', 'Bea Doppelt', 'Doppelt;Bea;;;', 'TEL;type=CELL;type=pref:0170 1000004', 'item1.TEL:0341 1000009', 'item1.X-ABLabel:Garten', 'EMAIL:bea@example.org', 'NOTE:Mag Tee', 'BDAY;value=date:1980-05-17', 'PHOTO;ENCODING=b;TYPE=JPEG:' + FOTO)
    vc('U-DUP2', 'Beate D.', 'D.;Beate;;;', 'TEL;type=CELL:0170 1000005', 'item1.URL:https://example.org/b', 'item1.X-ABLabel:Seite', 'NOTE:Mag Kaffee')
    vc('U-DUP3', 'Bea', ';Bea;;;', 'TEL;type=CELL:(0170) 1000004')
    vc('U-LEO1', 'Leo', ';Leo;;;', 'TEL;type=CELL:0170 1000006'); vc('U-LEO2', 'Leo', ';Leo;;;', 'TEL;type=CELL:0170 1000007')
    vc('U-MAIL', 'Nur Mail', 'Mail;Nur;;;', 'EMAIL:nur@example.org'); vc('U-OHNE', '', ';;;;', 'TEL:0170 1000008')
    schreib('U-GRUPPE', 'BEGIN:VCARD\r\nVERSION:3.0\r\nN:Familie\r\nFN:Familie\r\nX-ADDRESSBOOKSERVER-KIND:group\r\nX-ADDRESSBOOKSERVER-MEMBER:urn:uuid:U-ADA\r\nX-ADDRESSBOOKSERVER-MEMBER:urn:uuid:U-DUP1\r\nUID:U-GRUPPE\r\nEND:VCARD\r\n')
    for i in range(20): vc(f'U-{i:03}', f'Person {i:03}', f'{i:03};Person;;;', f'TEL;type=CELL:0171 20000{i:02}')
def alt(name, nr, jetzt=None, stern=0):
    neu('raw_contacts', starred=stern); r = str(max(int(x[0]) for x in lies('raw_contacts', ['_id'])))
    sh('sqlite3 /data/data/com.android.providers.contacts/databases/contacts2.db ' + q(f"update raw_contacts set sourceid='mac:{name}|{nr}' where _id={r}")) # „content“ kann keine Doppelpunkte
    neu('data', raw_contact_id=int(r), mimetype='vnd.android.cursor.item/name', data1=jetzt or name); neu('data', raw_contact_id=int(r), mimetype='vnd.android.cursor.item/phone_v2', data1=nr, data2=2)
    return r

# ---------- Aufbau ----------
adb('root'); time.sleep(1.5); adb('wait-for-device'); adb('reverse', f'tcp:{PORT}', f'tcp:{PORT}')
sh(f'am force-stop {K}; pm clear {K}; pm clear com.android.providers.contacts; for r in READ_CONTACTS WRITE_CONTACTS CALL_PHONE READ_PHONE_STATE; do pm grant {K} android.permission.$r; done; rm -rf /sdcard/Android/data/{K}'); time.sleep(2)
shutil.rmtree(ORT, ignore_errors=True); os.makedirs(KARTEN); bestand()
srv = subprocess.Popen([sys.executable, os.path.dirname(os.path.abspath(__file__)) + '/nachbau.py', '--port', str(PORT), '--ordner', KARTEN], stdout=subprocess.DEVNULL, stderr=open(ORT + '/server.log', 'w'))
try:
    time.sleep(.7)
    t = sh(f'am broadcast -n de.schlenstedt.mp02.kalender/ch.punkt.mp02.calendar.Zugang --es user test@example.com --es pass test-test-test-test --es url http://127.0.0.1:{PORT}')
    pruefe('Anmeldung im Kalender hinterlegt', 'result=1' in t, t)
    pruefe('Anmeldung fuer Fremde (adb-Shell) gesperrt', 'test-test' not in subprocess.run([ADB, '-s', GER, 'shell', 'su 2000 content query --uri content://de.schlenstedt.mp02.kalender.anmeldung 2>&1'], capture_output=True).stdout.decode())
    seite(); time.sleep(3)  # erster Start nach dem Hochfahren ist langsam
    if 'Account {name=iCloud' in sh('dumpsys account'):
        seite(); taste(RUNTER); taste(RUNTER); taste(PUNKT); taste(RUNTER); taste(PUNKT); time.sleep(3)
        pruefe('Ausschalten nimmt Konto und Kontakte vom Telefon', not re.search('Account {name=iCloud', sh('dumpsys account')) and not hier())
    if fehler: sys.exit('Ausgangszustand nicht sauber, Abbruch')
    pruefe('Schreiben ist am Anfang aus', stand().get('schreiben') != 'true')
    alt('Ada Müller-Lüdenscheidt', '+49 170 1000001', stern=1); b1 = alt('Bea Doppelt', '0170 1000004'); b2 = alt('Beate D.', '0170 1000005'); b3 = alt('Bea', '+49 170 1000004')
    # wie beim Zusammenfuehren von Hand: doppelte Nummer beim dritten Eintrag entfernt, ein Name als namensgebend gesetzt
    sh(f"content delete --uri {CON}data --where " + q(f"raw_contact_id={b3} AND mimetype='vnd.android.cursor.item/phone_v2'")); setze('data', f"raw_contact_id={b2} AND mimetype='vnd.android.cursor.item/name'", is_super_primary=1)
    alt('Leo', '0170 1000006', jetzt='Leo Dresden'); alt('Leo', '0170 1000007'); alt('Nur Hier', '0170 9999999')
    # selbst angelegt, steht genauso in iCloud, hat hier aber eine Notiz: bleibt
    eigen = alt('Person 000', '0171 2000000'); neu('data', raw_contact_id=int(eigen), mimetype='vnd.android.cursor.item/note', data1='Notiz nur hier')
    sh('sqlite3 /data/data/com.android.providers.contacts/databases/contacts2.db ' + q(f"update raw_contacts set sourceid=null where _id={eigen}"))
    setze('aggregation_exceptions', '1=1', type=1, raw_contact_id1=int(b1), raw_contact_id2=int(b2))
    for b in (b1, b2): setze('aggregation_exceptions', '1=1', type=1, raw_contact_id1=int(b), raw_contact_id2=int(b3))
    vorher = {f: open(f, 'rb').read() for f in glob.glob(KARTEN + '/*')}

    print('-- erstes Holen, nur lesen'); waehle(); h = hier(); s = stand()
    pruefe('27 brauchbare Karten am Telefon', len(h) == 27, (len(h), s))
    pruefe('ohne Nummer, ohne Name, Gruppe ausgelassen', not {'U-MAIL', 'U-OHNE', 'U-GRUPPE'} & set(h))
    pruefe('Umlaute, zwei Nummern', h.get('U-ADA', [0]*4)[1:3] == ['Ada Müller-Lüdenscheidt', ['+49 170 1000001', '+49 341 1000002']], h.get('U-ADA'))
    pruefe('Firma zeigt Firmennamen', h['U-FIRMA'][1] == 'Autohaus Beispiel', h['U-FIRMA'])
    pruefe('Geburtstag ohne Jahr', ['--05-17'] in lies('data', ['data1'], f"raw_contact_id={h['U-ADA'][0]} AND mimetype='vnd.android.cursor.item/contact_event'"))
    a = {x[0]: x[1:] for x in lies('raw_contacts', ['_id', 'contact_id', 'starred', 'account_type'], 'deleted=0')}
    pruefe('Favorit umgezogen', a[h['U-ADA'][0]][1] == '1', a[h['U-ADA'][0]])
    pruefe('Zusammenfuehrung umgezogen', a[h['U-DUP1'][0]][0] == a[h['U-DUP2'][0]][0] == a[h['U-DUP3'][0]][0])
    d = lies('contacts', ['display_name'], '_id=' + a[h['U-DUP1'][0]][0]); pruefe('gewaehlter Name bleibt', d == [['Beate D.']], d)
    pruefe('Umbenennung umgezogen und wartet', h['U-LEO1'][1] == 'Leo Dresden' and h['U-LEO1'][3] == '1' and h['U-LEO2'][1] == 'Leo' and s.get('wartet') == '1', (h['U-LEO1'], s))
    rest = [x for x in lies('raw_contacts', ['display_name', 'account_type'], 'deleted=0') if x[1] == 'NULL']
    pruefe('alte Eintraege weg, „Nur Hier“ und der mit eigener Notiz bleiben', rest == [['Nur Hier', 'NULL'], ['Person 000', 'NULL']], rest)
    pruefe('Sicherungen beider Seiten da', len([x for x in sh(f'ls /sdcard/Android/data/{K}/files/sicherung').split() if x.startswith(('icloud', 'telefon'))]) == 2)
    pruefe('iCloud unveraendert', not zugriffe(0) and vorher == {f: open(f, 'rb').read() for f in glob.glob(KARTEN + '/*')})

    print('-- Lesen: Aenderung, Loeschung, Sperre, Fehlerfaelle')
    schreib('U-001', karte('U-001').replace('Person 001', 'Person Eins')); os.remove(KARTEN + '/U-002.vcf'); lauf(); h = hier()
    pruefe('Name aus iCloud neu, geloeschte weg', h['U-001'][1] == 'Person Eins' and 'U-002' not in h and len(h) == 26, len(h))
    for i in range(3, 8): os.rename(f'{KARTEN}/U-{i:03}.vcf', f'{ORT}/U-{i:03}.vcf')
    lauf(); pruefe('5 auf einmal verschwunden: Sperre', len(hier()) == 26 and stand().get('fehlt') == '5', stand())
    for i in range(3, 8): os.rename(f'{ORT}/U-{i:03}.vcf', f'{KARTEN}/U-{i:03}.vcf')
    lauf(); pruefe('wieder da: Sperre weg', len(hier()) == 26 and stand().get('fehlt') == '0', stand())
    for art in ('leer', 'abgeschnitten', '500', '401'):
        schreib('U-009', karte('U-009').replace('REV:', 'NOTE:' + art + '\r\nREV:')); steuer(f'fehler?art={art}&n=20'); lauf(); s = stand(); steuer('fehler?art=500&n=0')
        pruefe(f'Serverfehler „{art}“: nichts verloren, Meldung', len(hier()) == 26 and s.get('fehler'), s)
    lauf(); pruefe('danach wieder gut', len(hier()) == 26 and not stand().get('fehler'), stand())
    lies_id = hier()['U-010'][0]; setze('data', f"raw_contact_id={lies_id} AND mimetype='vnd.android.cursor.item/name'", data1='Hier Geaendert')
    schreib('U-010', karte('U-010').replace('REV:', 'NOTE:x\r\nREV:')); lauf()
    pruefe('ohne Schreiben: Aenderung hier bleibt und wartet, kein Zugriff', hier()['U-010'][1] == 'Hier Geaendert' and not zugriffe(0), stand())

    print('-- Schreiben einschalten'); vor = {u: karte(u) for u in ('U-LEO1', 'U-ADA', 'U-010')}; waehle(zeile_jetzt() + 1, ja=1)
    s = stand(); pruefe('Schreiben an, Wartendes gesendet', s.get('schreiben') == 'true' and s.get('wartet') == '0' and 'FN:Leo Dresden' in karte('U-LEO1') and 'FN:Hier Geaendert' in karte('U-010') and 'NOTE:x' in karte('U-010'), (s, karte('U-LEO1')))
    pruefe('vollstaendige Sicherung vor dem Schreiben', len([x for x in sh(f'ls /sdcard/Android/data/{K}/files/sicherung').split() if x.startswith(('icloud', 'telefon'))]) == 4)
    k = karte('U-DUP2') if os.path.exists(KARTEN + '/U-DUP2.vcf') else ''; flach = k.replace('\r\n ', '')
    pruefe('Zusammengefuehrte: in iCloud eine Karte, die mit dem gewaehlten Namen', k and not os.path.exists(KARTEN + '/U-DUP1.vcf') and not os.path.exists(KARTEN + '/U-DUP3.vcf') and 'FN:Beate D.' in k, k[:500])
    pruefe('alles dabei: Nummern je einmal, Mail, Beschriftung, Notizen, Geburtstag, Foto', flach.count('TEL') == 3 and all(x in flach for x in ('1000004', '1000005', 'item2.TEL:0341 1000009', 'item2.X-ABLabel:Garten', 'item1.X-ABLabel:Seite', 'bea@example.org', 'NOTE:Mag Kaffee\\nMag Tee', 'BDAY;value=date:1980-05-17', FOTO)), k[:900])
    pruefe('Gruppe nennt die verbliebene Karte', 'urn:uuid:U-DUP2' in karte('U-GRUPPE') and 'U-DUP1' not in karte('U-GRUPPE') and 'U-ADA' in karte('U-GRUPPE'), karte('U-GRUPPE'))
    h = hier(); pruefe('am Telefon ein Eintrag mit drei Nummern, die alten Karten gesichert', 'U-DUP1' not in h and 'U-DUP3' not in h and len(h['U-DUP2'][2]) == 3 and h['U-DUP2'][3] == '0' and all(f'vorher_U-DUP{i}' in sh(f'ls /sdcard/Android/data/{K}/files/sicherung') for i in (1, 2, 3)), h.get('U-DUP2'))
    ab = protokoll_n(); lauf(); pruefe('danach nichts mehr zu tun', not zugriffe(ab) and stand().get('wartet') == '0', zugriffe(ab))
    a1, a2 = h['U-018'][0], h['U-019'][0]; setze('raw_contacts', f'_id={a2}', starred=1); setze('aggregation_exceptions', '1=1', type=1, raw_contact_id1=int(a1), raw_contact_id2=int(a2))
    neu('data', raw_contact_id=int(a1), mimetype='vnd.android.cursor.item/phone_v2', data1='0170 6666666', data2=2); ab = protokoll_n(); lauf(); lauf(); h = hier()
    eins = [u for u in ('U-018', 'U-019') if os.path.exists(f'{KARTEN}/{u}.vcf')]
    pruefe('spaeter zusammengefuehrt, zugleich Nummer dazu: eine Karte, nichts verloren', len(eins) == 1 and all(x in karte(eins[0]) for x in ('2000018', '2000019', '6666666')) and zugriffe(ab).count('DELETE') == 1, (eins, zugriffe(ab)))
    pruefe('Favorit bleibt', lies('raw_contacts', ['starred'], f'_id={h[eins[0]][0]}') == [['1']])
    r = h['U-ADA'][0]
    neu('data', raw_contact_id=int(r), mimetype='vnd.android.cursor.item/phone_v2', data1='0170 5555555', data2=2); sh(f"content delete --uri {CON}data --where " + q(f"raw_contact_id={r} AND data1='+49 341 1000002'"))
    lauf(); k = karte('U-ADA'); soll = vor['U-ADA'].replace('item1.TEL:+49 341 1000002\r\nitem1.X-ABLabel:Ferienhaus\r\n', '').replace('END:VCARD', 'TEL;type=CELL;type=VOICE:0170 5555555\r\nEND:VCARD')
    pruefe('Nummer dazu und weg, Foto und alles Unbekannte Byte fuer Byte gleich', k == soll, k[:900])
    pruefe('danach sauber, Favorit bleibt', hier()['U-ADA'][3] == '0' and lies('raw_contacts', ['starred'], f'_id={r}') == [['1']])
    rf = h['U-FIRMA'][0]; neu('data', raw_contact_id=int(rf), mimetype='vnd.android.cursor.item/name', data1='Autohaus Neu'); lauf()
    pruefe('Firma umbenannt, Abteilung bleibt', 'ORG:Autohaus Neu;Werkstatt' in karte('U-FIRMA') and 'FN:Autohaus Neu' in karte('U-FIRMA') and 'N:;;;;' in karte('U-FIRMA'), karte('U-FIRMA'))
    ab = protokoll_n(); setze('contacts', f"_id={lies('raw_contacts', ['contact_id'], 'sourceid=' + repr('U-011'))[0][0]}", starred=1); lauf()
    pruefe('nur Favorit: nichts gesendet', not zugriffe(ab) and hier()['U-011'][3] == '0', zugriffe(ab))

    print('-- neuer Kontakt, auch bei verlorener Antwort')
    def frisch(name, nr):
        neu('raw_contacts', account_name='iCloud', account_type=TYP); r = max(int(x[0]) for x in lies('raw_contacts', ['_id']))
        neu('data', raw_contact_id=r, mimetype='vnd.android.cursor.item/name', data1=name); neu('data', raw_contact_id=r, mimetype='vnd.android.cursor.item/phone_v2', data1=nr, data2=2)
    frisch('Neu Vom Telefon', '0170 7000001'); lauf(); alle = lambda t: [f for f in glob.glob(KARTEN + '/*') if t in open(f, encoding='utf-8').read()]
    pruefe('neu angelegt', len(alle('FN:Neu Vom Telefon')) == 1)
    frisch('Antwort Verloren', '0170 7000002'); steuer('putverlust?n=1'); lauf(); lauf(); lauf()
    pruefe('nicht doppelt, hier und dort einmal', len(alle('FN:Antwort Verloren')) == 1 and len([1 for x in hier().values() if x[1] == 'Antwort Verloren']) == 1 and stand().get('wartet') == '0', (alle('FN:Antwort Verloren'), stand()))

    print('-- Konflikte'); h = hier(); n = 'mimetype=' + repr('vnd.android.cursor.item/name')
    for u in ('U-012', 'U-013'): setze('data', f"raw_contact_id={h[u][0]} AND {n}", data1='Telefon ' + u); schreib(u, karte(u).replace('FN:Person', 'FN:Wolke'))
    neu('data', raw_contact_id=int(h['U-014'][0]), mimetype='vnd.android.cursor.item/phone_v2', data1='0170 8000001', data2=2); schreib('U-014', karte('U-014').replace('FN:Person', 'FN:Wolke'))
    ab = protokoll_n(); lauf(); s = stand()
    pruefe('beidseitig umbenannt: gefragt, nichts ueberschrieben', s.get('konflikte') == '2' and 'FN:Wolke' in karte('U-012') and hier()['U-012'][1] == 'Telefon U-012', s)
    pruefe('verschiedene Felder: zusammengefuehrt', 'FN:Wolke' in karte('U-014') and '0170 8000001' in karte('U-014') and hier()['U-014'][1].startswith('Wolke'), karte('U-014'))
    erst = lies('raw_contacts', ['sourceid'], "sync4 LIKE 'name:%'")[0][0]
    waehle(0, ja=0); waehle(0, ja=1); h = hier(); andere = ({'U-012', 'U-013'} - {erst}).pop()
    pruefe('Antwort iCloud gilt', h[erst][1].startswith('Wolke') and 'FN:Wolke' in karte(erst), h[erst]); pruefe('Antwort Telefon gilt', 'FN:Telefon' in karte(andere) and h[andere][1].startswith('Telefon'), karte(andere))
    neu('data', raw_contact_id=int(h['U-015'][0]), mimetype='vnd.android.cursor.item/phone_v2', data1='0170 8000002', data2=2); os.remove(KARTEN + '/U-015.vcf'); lauf()
    pruefe('hier geaendert, dort geloescht: gefragt', 'U-015' in hier() and stand().get('konflikte') == '1', stand())
    waehle(0, ja=1); pruefe('Behalten legt neu an', len(alle('0170 8000002')) == 1 and stand().get('wartet') == '0', stand())

    print('-- Loeschen am Telefon'); h = hier(); weg = lambda u: sh(f"content delete --uri {CON}raw_contacts --where " + q(f"_id={h[u][0]}"))
    weg('U-016'); lauf(); pruefe('eine Loeschung geht nach iCloud, alte Karte gesichert', not os.path.exists(KARTEN + '/U-016.vcf') and 'vorher_U-016' in sh(f'ls /sdcard/Android/data/{K}/files/sicherung'))
    weg('U-017'); schreib('U-017', karte('U-017').replace('REV:', 'NOTE:neu\r\nREV:')); lauf(); pruefe('hier geloescht, dort geaendert: kommt zurueck', 'U-017' in hier() and os.path.exists(KARTEN + '/U-017.vcf'))
    for i in range(3, 8): weg(f'U-{i:03}')
    lauf(); pruefe('5 Loeschungen: Sperre', all(os.path.exists(f'{KARTEN}/U-{i:03}.vcf') for i in range(3, 8)) and stand().get('weg') == '5', stand())
    waehle(2); pruefe('Zurueckholen', all(f'U-{i:03}' in hier() for i in range(3, 8)) and stand().get('weg') == '0', stand()); h = hier()
    for i in range(3, 8): weg(f'U-{i:03}')
    lauf(); waehle(0, ja=1); pruefe('bestaetigt: 5 in iCloud geloescht', not any(os.path.exists(f'{KARTEN}/U-{i:03}.vcf') for i in range(3, 8)) and stand().get('weg') == '0', stand())
    t = sh('dumpsys jobscheduler'); t = t[t.find('/51: '):][:2500]; m = re.search(r'(?:latency|delay|Minimum latency)[^\n]*', t); pruefe('naechster Lauf geplant, kein 4-Stunden-Takt', '/51: ' in sh('dumpsys jobscheduler') and 'PERIODIC' not in t.split('JOB #')[0], m and m[0])
    ab = protokoll_n(); lauf(); pruefe('Ruhelauf: Stand gleich, keine Liste geholt', not zugriffe(ab) and not [z for z in open(ORT + '/protokoll.txt').readlines()[ab:] if z.startswith('REPORT')])
    frisch('Nie Gesendet', '0170 7000003'); setze('data', f"raw_contact_id={hier()['U-011'][0]} AND mimetype='vnd.android.cursor.item/name'", data1='Nur Hier Umbenannt')
    n = len(hier()); seite(); taste(RUNTER); taste(RUNTER); taste(PUNKT); taste(RUNTER); taste(PUNKT); time.sleep(4)
    rest = sorted(x[0] for x in lies('raw_contacts', ['display_name', 'account_type'], 'deleted=0') if x[1] == 'NULL')
    pruefe('Ausschalten: iCloud-Kontakte weg, Ungesendetes bleibt am Telefon', n > 10 and not hier() and rest == ['Nie Gesendet', 'Nur Hier', 'Nur Hier Umbenannt', 'Person 000'], (n, rest))
    t = sh(f'logcat -d -b crash'); pruefe('kein Absturz', K not in t, t[-1500:])
finally:
    srv.terminate()
print('FERTIG, Fehler:', fehler); sys.exit(fehler > 0)
