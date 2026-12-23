import Foundation

/// Sprache wie der Mac: Deutsch oder Englisch.
let aufDeutsch = Locale.preferredLanguages.first?.hasPrefix("de") ?? false
func tx(_ de: String, _ en: String) -> String { aufDeutsch ? de : en }

struct Fehler: Error { let text: String; init(_ t: String) { text = t } }

struct Ergebnis {
    var code: Int32; var aus: Data
    var text: String { String(decoding: aus, as: UTF8.self).replacingOccurrences(of: "\r", with: "") }
}

/// Haelt den laufenden Prozess fest, damit „Abbrechen“ ihn beenden kann.
final class Griff: @unchecked Sendable {
    private let schloss = NSLock(); private var p: Process?; private var weg = false
    var abgebrochen: Bool { schloss.lock(); defer { schloss.unlock() }; return weg }
    func setze(_ neu: Process?) { schloss.lock(); p = neu; let w = weg; schloss.unlock(); if w { neu?.terminate() } }
    func abbrechen() { schloss.lock(); weg = true; let q = p; schloss.unlock(); if q?.isRunning == true { q?.terminate() } }
}

/// Programm ausfuehren. Eingaben (auch Passwoerter) gehen ueber die Standardeingabe, nie als Argument und nie in eine Datei.
func lauf(_ programm: String, _ args: [String], ein: Data? = nil, frist: Double = 30, griff: Griff? = nil) async -> Ergebnis {
    await withCheckedContinuation { fertig in
        DispatchQueue.global().async {
            let p = Process(); p.executableURL = URL(fileURLWithPath: programm); p.arguments = args
            let aus = Pipe(), rein = Pipe()
            p.standardOutput = aus; p.standardError = FileHandle.nullDevice
            p.standardInput = ein == nil ? FileHandle.nullDevice : rein
            do { try p.run() } catch { fertig.resume(returning: Ergebnis(code: -1, aus: Data())); return }
            griff?.setze(p)
            let ende = DispatchWorkItem { if p.isRunning { p.terminate() } }
            DispatchQueue.global().asyncAfter(deadline: .now() + frist, execute: ende)
            if let ein { try? rein.fileHandleForWriting.write(contentsOf: ein); try? rein.fileHandleForWriting.close() }
            let d = aus.fileHandleForReading.readDataToEndOfFile()
            p.waitUntilExit(); ende.cancel(); griff?.setze(nil)
            fertig.resume(returning: Ergebnis(code: p.terminationStatus, aus: d))
        }
    }
}

/// In einfache Anfuehrungszeichen, sicher fuer die Shell des Telefons.
func q(_ s: String) -> String { "'" + s.replacingOccurrences(of: "'", with: "'\\''") + "'" }

struct Telefon {
    enum Lage: Equatable { case fehlt, nichtErlaubt, da(String) }
    let nr: String

    // Vorhandenes adb zuerst: zwei verschiedene Fassungen beenden sich gegenseitig den Dienst.
    static let adb: String = ["/opt/homebrew/bin/adb", "/usr/local/bin/adb", Bundle.main.path(forResource: "adb", ofType: nil) ?? ""]
        .first { FileManager.default.isExecutableFile(atPath: $0) } ?? ""

    /// KUCKUCK_GERAET legt das Geraet fest (zum Testen); Emulatoren zaehlen sonst nie, ein MP02 geht anderen Telefonen vor.
    static func suchen() async -> Lage {
        let zeilen = await lauf(adb, ["devices", "-l"], frist: 15).text.split(separator: "\n").dropFirst().map { $0.split(separator: " ").map(String.init) }.filter { $0.count > 1 }
        if let fest = ProcessInfo.processInfo.environment["KUCKUCK_GERAET"] {
            return zeilen.contains { $0[0] == fest && $0[1] == "device" } ? .da(fest) : .fehlt
        }
        let echte = zeilen.filter { !$0[0].hasPrefix("emulator-") }
        let da = echte.filter { $0[1] == "device" }
        if let g = da.first(where: { $0.contains("model:MP02") }) ?? da.first { return .da(g[0]) }
        return echte.contains { $0[1] == "unauthorized" } ? .nichtErlaubt : .fehlt
    }

    /// Befehl in der Shell des Telefons; er selbst geht ueber die Standardeingabe, ausser es gibt eigene Eingabedaten.
    @discardableResult func sh(_ befehl: String, ein: Data? = nil, frist: Double = 30) async -> Ergebnis {
        if let ein { return await lauf(Self.adb, ["-s", nr, "shell", "-T", befehl], ein: ein, frist: frist) }
        return await lauf(Self.adb, ["-s", nr, "shell", "-T", "sh"], ein: Data((befehl + "\n").utf8), frist: frist)
    }

    func frei() async -> Int64? {
        let z = await sh("df -k /sdcard").text.split(separator: "\n").last?.split(separator: " ") ?? []
        return z.count > 3 ? Int64(z[3]).map { $0 * 1024 } : nil
    }

    /// Erst unter anderem Namen, dann geprueft umbenennen: nie bleibt eine halbe Datei unter dem richtigen Namen.
    /// Der Zwischenname ist reines ASCII, denn Process zerlegt Umlaute in Argumenten; der richtige Name geht ueber die Standardeingabe.
    func senden(_ datei: URL, nach ziel: String, griff: Griff, bytes: @escaping @Sendable (Int64) -> Void) async throws {
        let teil = "/sdcard/.kuckuck.teil", soll = groesse(datei)
        guard await sh("mkdir -p \(q((ziel as NSString).deletingLastPathComponent))").code == 0 else { throw Fehler(tx("Das Telefon nimmt den Ordner nicht an", "The phone refused the folder")) }
        let blick = Task { while !Task.isCancelled {
            try? await Task.sleep(nanoseconds: 800_000_000)
            if Task.isCancelled { return }
            if let n = Int64(await sh("stat -c %s \(q(teil)) 2>/dev/null").text.trimmingCharacters(in: .whitespacesAndNewlines)), !Task.isCancelled { bytes(n) }
        } }
        let r = await lauf(Self.adb, ["-s", nr, "push", datei.path, teil], frist: 7200, griff: griff)
        blick.cancel()
        let ist = Int64(await sh("stat -c %s \(q(teil)) 2>/dev/null").text.trimmingCharacters(in: .whitespacesAndNewlines))
        if griff.abgebrochen || r.code != 0 || ist != soll {
            await sh("rm -f \(q(teil))")
            throw Fehler(griff.abgebrochen ? tx("Abgebrochen", "Cancelled") : tx("Nicht angekommen", "Did not arrive"))
        }
        guard await sh("mv -f \(q(teil)) \(q(ziel))").code == 0 else { throw Fehler(tx("Nicht angekommen", "Did not arrive")) }
        bytes(soll)
    }

    // ---------- Zugaenge ----------

    /// Eigenes Hilfsprogramm auf dem Telefon ausfuehren; die Werte gehen als Base64-Zeile ueber die Standardeingabe.
    private func helfer(_ klasse: String, _ werte: Any) async -> Ergebnis? {
        guard let jar = Bundle.main.path(forResource: "telefon", ofType: "jar"), let j = try? JSONSerialization.data(withJSONObject: werte) else { return nil }
        let fern = "/data/local/tmp/kuckuck-telefon.jar"
        guard await lauf(Self.adb, ["-s", nr, "push", jar, fern]).code == 0 else { return nil }
        let r = await sh("CLASSPATH=\(fern) app_process /system/bin \(klasse)", ein: Data((j.base64EncodedString() + "\n").utf8), frist: 40)
        await sh("rm -f \(fern)")
        return r
    }

    func wlan(name: String, passwort: String) async -> Bool {
        await sh("svc wifi enable")
        return await helfer("Wlan neu", [["s": name, "p": passwort]])?.code == 0
    }

    func kalender(id: String, passwort: String) async -> Bool {
        await sh("am broadcast -n de.schlenstedt.mp02.kalender/ch.punkt.mp02.calendar.Zugang --es user \(q(id)) --es pass \(q(passwort))").text.contains("result=1")
    }

    /// AnkiDroid nimmt keinen Zugang von aussen an, darum fuellt ein Hilfsprogramm die offene Anmeldung (telefon/Anmelden.java).
    func ankiOffen() async -> Bool {
        await sh("dumpsys window | grep mCurrentFocus").text.contains("com.ichi2.anki/com.ichi2.anki.account.")
    }
    /// nil = angemeldet abgeschickt, sonst was nicht ging.
    func anki(mail: String, passwort: String) async -> String? {
        let r = await helfer("Anmelden", ["u": mail, "p": passwort])?.text.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        switch r {
        case "ok": return nil
        case "nicht-offen": return tx("Die Anmeldung ist nicht mehr offen", "The login is no longer open")
        case "druecken": return tx("Am Telefon noch auf Anmelden drücken", "Press Log in on the phone")
        default: return tx("Bitte am Telefon eintippen", "Please type it on the phone")
        }
    }
    /// Anmeldeseite der Bahn in Fennec (telefon/Bahn.java). Ohne Werte wird nur nachgesehen, ob sie offen ist. nil = geklappt.
    func bahn(mail: String = "", passwort: String = "", nur: Bool = false) async -> String? {
// Bildschirm an und die Tastensperre weg (sie kommt nach 30 Sekunden), sonst ist keine Seite zu sehen
        await sh("input keyevent 224; wm dismiss-keyguard; sleep 1")
        let r = await helfer("Bahn", ["u": mail, "p": passwort, "nur": nur])?.text.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        switch r {
        case "ok": return nil
        case "nicht-offen": return tx("Am Telefon ist die Anmeldeseite der Bahn nicht offen", "The Bahn login page is not open on the phone")
        case "fremd": return tx("Die offene Seite gehört nicht zur Bahn", "The open page is not a Bahn page")
        case "weiter": return tx("Am Telefon auf Weiter drücken, dann noch einmal", "Press Continue on the phone, then try again")
        case "kein-passwort": return tx("Das Telefon zeigt kein Feld für das Passwort", "The phone shows no password field")
        case "druecken": return tx("Am Telefon noch auf Anmelden drücken", "Press Log in on the phone")
        default: return tx("Bitte am Telefon eintippen", "Please type it on the phone")
        }
    }
    func ticketsFassung() async -> Int {
        let r = await sh("dumpsys package de.schlenstedt.mp02.tickets | grep -m1 versionCode").text
        return r.range(of: "versionCode=[0-9]+", options: .regularExpression).flatMap { Int(r[$0].dropFirst(12)) } ?? 0
    }

    // ---------- Textlisten (Podcasts, Radio) ----------

    /// nil = nicht lesbar (dann nie zurueckschreiben), "" = noch nicht da.
    func lesen(_ pfad: String) async -> String? {
        let r = await sh("if [ -e \(q(pfad)) ]; then cat \(q(pfad)) && echo OK; else echo OK; fi")
        guard r.code == 0, r.text.hasSuffix("OK\n") else { return nil }
        return String(r.text.dropLast(3))
    }
    func schreiben(_ pfad: String, _ text: String) async -> Bool {
        let d = Data(text.utf8)
        return await sh("mkdir -p \(q((pfad as NSString).deletingLastPathComponent)) && cat > \(q(pfad + ".teil")) && [ $(stat -c %s \(q(pfad + ".teil"))) = \(d.count) ] && mv -f \(q(pfad + ".teil")) \(q(pfad))", ein: d).code == 0
    }
}

func groesse(_ u: URL) -> Int64 { ((try? FileManager.default.attributesOfItem(atPath: u.path))?[.size] as? NSNumber)?.int64Value ?? 0 }
