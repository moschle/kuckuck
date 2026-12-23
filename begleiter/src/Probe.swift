#if PROBE
import AppKit

/// Nur im Pruefbau: dieselben Funktionen ohne Maus rufen und Fenster als Bild ablegen. KUCKUCK_GERAET muss gesetzt sein.
@MainActor func bild(_ pfad: String) async {
    try? await Task.sleep(nanoseconds: 500_000_000)
    let v = App.selbst.fenster.contentView!; v.layoutSubtreeIfNeeded()
    let r = v.bitmapImageRepForCachingDisplay(in: v.bounds)!; v.cacheDisplay(in: v.bounds, to: r)
    try? r.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: pfad))
}
@MainActor func ruhe() async -> String { // wartet, bis nichts mehr laeuft
    while true {
        try? await Task.sleep(nanoseconds: 150_000_000)
        switch App.m.blatt { case .laeuft, .stand: continue; case .meldung(let a, let b): return a + (b.isEmpty ? "" : " | " + b); case nil: return "-"; default: return "Blatt" }
    }
}
@MainActor func probe(_ a: [String]) async {
    // am echten Telefon nur „bahn … nur“: fuellt die Anmeldeseite mit Probetext und drueckt nichts
    guard let g = ProcessInfo.processInfo.environment["KUCKUCK_GERAET"], g.hasPrefix("emulator-") || (a[0] == "bahn" && a.last == "nur") else { print("KUCKUCK_GERAET fehlt"); return }
    let m = App.m, us = a.dropFirst().map { URL(fileURLWithPath: $0) }
    if a[0] != "plan" { m.lage = await Telefon.suchen(); guard m.telefon != nil else { print("kein Geraet"); return } }
    let t = m.telefon ?? Telefon(nr: "-")
    switch a[0] {
    case "plan": for s in (await planen(us, a[1] == "buch" ? .buch : .musik)).stuecke { print(s.ziel, s.wandeln, s.bytes) }
    case "musik", "buch": m.weg = [.start, a[0] == "musik" ? .musik : .buecher]; m.aufspielenStart(us, a[0] == "musik" ? .musik : .buch)
        if let d = ProcessInfo.processInfo.environment["BILD"] { while true { if case .stand(let s) = m.blatt, s.anteil > 0.2 { break }; try? await Task.sleep(nanoseconds: 50_000_000) }; await bild(d) }
        print(await ruhe())
    case "abbruch": m.aufspielenStart(us, .musik); while true { if case .stand(let s) = m.blatt, s.anteil > 0.1 { break }; try? await Task.sleep(nanoseconds: 50_000_000) }; m.druecken(); print(await ruhe())
    case "ticket": m.ticketStart(us); print(await ruhe(), UserDefaults.standard.object(forKey: "ticketBis") ?? "-")
    case "karte": m.ticketStart(us); let a1 = await ruhe(); guard case .formular(let f) = m.blatt else { print(a1); return }; f.senden([a[2]]); print(await ruhe())
    case "nummer": m.karteTippen(); if case .formular(let f) = m.blatt { f.senden([a[1], a[2]]) }; print(await ruhe())
    case "wlan": print(await t.wlan(name: a[1], passwort: a[2]))
    case "kalender": print(await t.kalender(id: a[1], passwort: a[2]))
    case "anki": print(await t.ankiOffen(), await t.anki(mail: a[1], passwort: a[2]) ?? "ok")
    case "bahn": print(await t.bahn(mail: a.count > 1 ? a[1] : "", passwort: a.count > 2 ? a[2] : "", nur: a.last == "nur") ?? "ok")
    case "suche": for s in (try? await Sendungen.suchen(a[1])) ?? [] { print(s.name, s.adresse) }
    case "dazu": print(await Sendungen.dazu(Sendung(name: a[2], adresse: a[3], radio: a[1] == "radio"), t))
    case "weg": print(await Sendungen.weg(Sendung(name: a[2], adresse: a[3], radio: a[1] == "radio"), t))
    case "loeschen": let art: Art = a[1] == "buch" ? .buch : .musik; for e in art == .buch ? await t.buecher() : await t.alben() where e.titel == a[2] { print(await t.loeschen(e, art)) }
    case "bilder":
        let d = a[1] + "/"
        for (n, s) in [("start", Seite.start), ("musik", .musik), ("buecher", .buecher), ("sendungen", .sendungen), ("karten", .karten), ("zugaenge", .zugaenge)] {
            m.weg = s == .start ? [.start] : [.start, s]; try? await Task.sleep(nanoseconds: 1_500_000_000); await bild(d + n + ".png")
        }
        m.weg = [.start, .musik]; try? await Task.sleep(nanoseconds: 1_500_000_000); if m.zeilen.count > 1 { m.wahl = 1; m.druecken(); await bild(d + "frage.png"); m.blatt = nil }
        m.wlan("Beispielnetz"); await bild(d + "formular.png"); m.blatt = .meldung("Fertig", ""); await bild(d + "fertig.png"); m.blatt = nil
        m.lage = .fehlt; await bild(d + "ohne.png")
    case "bedienung": // Tasten und Rueckwege, ohne Fenster
        m.weg = [.start]; m.bewegen(-1); print(m.wahl == 0); m.bewegen(1); m.bewegen(1); m.druecken(); print(m.seite == .sendungen, m.wahl == 0)
        m.zurueck(); m.zurueck(); print(m.weg == [.start], !m.fallenlassen(us))
        m.weg = [.start, .musik]; try? await Task.sleep(nanoseconds: 1_500_000_000); let vorher = m.eintraege.count
        m.bewegen(1); m.druecken(); m.druecken(); try? await Task.sleep(nanoseconds: 700_000_000); print("Nein:", m.blatt == nil, await t.alben().count == vorher)
        m.wahl = 1; m.druecken(); m.bewegen(1); m.druecken(); print("Ja:", await ruhe(), await t.alben().count == vorher - 1)
    default: print("?")
    }
}
#endif
