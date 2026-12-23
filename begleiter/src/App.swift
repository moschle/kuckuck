import AppKit
import CoreText
import SwiftUI
import UniformTypeIdentifiers

// Begleit-App: eine linke Kante, zwei Schriftgroessen, Weiss oder halbes Weiss, nichts am unteren Rand (siehe DESIGN.md).

let grund = Color(red: 0, green: 14/255, blue: 0), grau = Color(red: 0.25, green: 0.25, blue: 0.25), leise = Color.white.opacity(0.5)
let gross: CGFloat = 40, klein: CGFloat = 22, kante: CGFloat = 48
func schrift(_ g: CGFloat) -> Font { .custom("NotoSansDisplay-Regular", size: g) }

struct Zeile { var text: String; var rechts = ""; var leise = false; var tun: (() -> Void)? } // leise: Zusatz unter einer Meldung
struct Formular { var felder: [String]; var werte: [String]; var geheim: Int?; var senden: ([String]) -> Void }

enum Seite: Equatable { case start, musik, buecher, sendungen, karten, zugaenge, wlan }

/// Was gerade zu sehen ist. Listen haben Zeilen; alles andere liegt als Blatt darueber und kehrt zur Liste zurueck.
enum Blatt { case formular(Formular), auswahl([Zeile]), meldung(String, String), laeuft(String), stand(Stand), frage(String, () -> Void) }

@MainActor final class Modell: ObservableObject {
    @Published var lage: Telefon.Lage = .fehlt
    @Published var weg: [Seite] = [.start] { didSet { wahl = 0; laden() } }
    @Published var wahl = 0
    @Published var blatt: Blatt? { didSet { wahl = 0 } }
    @Published var eintraege: [Eintrag] = []
    @Published var sendungen: [Sendung] = []
    @Published var netze: [String] = []
    @Published var frei: Int64?
    private var griff = Griff(), stand = 0
    var gleichBahn = CommandLine.arguments.contains("--bahn") // oeffnet das Fenster gleich mit der Anmeldung der Bahn

    var telefon: Telefon? { if case .da(let n) = lage { return Telefon(nr: n) }; return nil }
    var seite: Seite { weg.last! }

    func wachen() { Task { while true {
        let l = await Telefon.suchen()
        if l != lage { lage = l; if telefon != nil { laden() } }
        if gleichBahn, telefon != nil, blatt == nil { gleichBahn = false; weg = [.start, .zugaenge]; bahn() }
        try? await Task.sleep(nanoseconds: 2_500_000_000)
    } } }

    func laden() {
        stand += 1; let meins = stand, s = seite; eintraege = []; sendungen = []
        guard let t = telefon else { return }
        Task {
            switch s {
            case .musik, .buecher:
                let e = s == .musik ? await t.alben() : await t.buecher(), f = await t.frei()
                if meins == stand { eintraege = e; frei = f }
            case .sendungen: let r = await Sendungen.lesen(t) ?? []; if meins == stand { sendungen = r }
            case .wlan: let n = await bekannteNetze(); if meins == stand { netze = n }
            default: break
            }
        }
    }

    // ---------- Zeilen ----------

    var zeilen: [Zeile] {
        switch blatt {
        case .auswahl(let z): return z
        case .meldung(let a, let b): return [Zeile(text: a, tun: { self.blatt = nil })] + (b.isEmpty ? [] : [Zeile(text: b, leise: true)])
        case .laeuft(let a): return [Zeile(text: a)]
        case .stand: return [Zeile(text: tx("Abbrechen", "Cancel"), tun: { self.griff.abbrechen() })]
        case .frage(_, let ja): return [Zeile(text: tx("Nein", "No"), tun: { self.blatt = nil }), Zeile(text: tx("Ja", "Yes"), tun: ja)]
        case .formular: return []
        case nil: break
        }
        func geh(_ de: String, _ en: String, _ s: Seite) -> Zeile { Zeile(text: tx(de, en), tun: { self.weg.append(s) }) }
        switch seite {
        case .start: return [geh("Musik", "Music", .musik), geh("Hörbücher", "Audiobooks", .buecher), geh("Podcasts und Radio", "Podcasts and radio", .sendungen), geh("Karten", "Cards", .karten), geh("Zugänge", "Accounts", .zugaenge)]
        case .musik, .buecher:
            let art: Art = seite == .musik ? .musik : .buch
            return [Zeile(text: tx("Hinzufügen", "Add"), rechts: frei.map { tx("\(gb($0)) frei", "\(gb($0)) free") } ?? "", tun: { self.waehlen(ordner: true) { self.aufspielenStart($0, art) } })]
                + eintraege.map { e in Zeile(text: e.titel, tun: { self.fragen(e.titel) { await $0.loeschen(e, art) } }) }
        case .sendungen:
            return [Zeile(text: tx("Neuer Podcast", "New podcast"), tun: podcastNeu), Zeile(text: tx("Neuer Sender", "New station"), tun: senderNeu)]
                + sendungen.map { s in Zeile(text: s.name, rechts: s.radio ? "Radio" : "", tun: { self.fragen(s.name) { await Sendungen.weg(s, $0) } }) }
        case .karten:
            var z = [Zeile(text: tx("Neues Bild", "New image"), tun: { self.waehlen(ordner: false) { self.ticketStart($0) } }), Zeile(text: tx("Nummer eintippen", "Type a number"), tun: karteTippen)]
            if let b = UserDefaults.standard.object(forKey: "ticketBis") as? Date, b > Date() { z.append(Zeile(text: tx("D-Ticket bis ", "D-Ticket until ") + datum(b), leise: true)) }
            return z
        case .zugaenge: return [geh("WLAN", "Wi-Fi", .wlan), Zeile(text: tx("Kalender", "Calendar"), tun: kalender), Zeile(text: "Anki", tun: anki), Zeile(text: "Bahn", tun: bahn)]
        case .wlan: return [Zeile(text: tx("Anderes Netz", "Other network"), tun: { self.wlan("") })] + netze.map { n in Zeile(text: n, tun: { self.wlan(n) }) }
        }
    }

    func datum(_ d: Date) -> String {
        let f = DateFormatter(); f.locale = Locale(identifier: aufDeutsch ? "de_DE" : "en_GB"); f.timeZone = TimeZone(identifier: "Europe/Berlin")
        f.dateFormat = aufDeutsch ? "d. MMMM, H:mm 'Uhr'" : "d MMMM, H:mm"; return f.string(from: d)
    }

    func zurueck() {
        if case .laeuft = blatt { return }; if case .stand = blatt { return }
        if blatt != nil { blatt = nil } else if weg.count > 1 { weg.removeLast() }
    }
    func bewegen(_ n: Int) { let z = zeilen; var i = wahl + n; while z.indices.contains(i) { if z[i].tun != nil { wahl = i; return }; i += n } }
    func druecken() { let z = zeilen; if z.indices.contains(wahl) { z[wahl].tun?() } }

    /// Arbeit am Telefon; danach „Fertig“ fuer einen Moment oder die Meldung, bis sie weggedrueckt wird.
    private func arbeit(_ was: String, _ tun: @escaping (Telefon) async -> String?) {
        guard let t = telefon else { return }
        blatt = .laeuft(was)
        Task { if let f = await tun(t) { blatt = .meldung(tx("Nicht geklappt", "Did not work"), f) } else { fertig("") } }
    }
    private func fertig(_ dazu: String) {
        blatt = .meldung(tx("Fertig", "Done"), dazu); laden()
        if dazu.isEmpty { Task { try? await Task.sleep(nanoseconds: 1_600_000_000); if case .meldung(_, "") = blatt { blatt = nil } } }
    }
    private func fragen(_ name: String, _ tun: @escaping (Telefon) async -> Bool) {
        blatt = .frage(tx("„\(name)“ vom Telefon löschen?", "Delete “\(name)” from the phone?")) { self.arbeit(tx("Löschen", "Deleting")) { await tun($0) ? nil : tx("Es ist noch auf dem Telefon", "It is still on the phone") } }
    }

    // ---------- Musik, Hoerbuecher, Ticket ----------

    func waehlen(ordner: Bool, _ dann: @escaping ([URL]) -> Void) {
        let p = NSOpenPanel(); p.canChooseDirectories = ordner; p.allowsMultipleSelection = ordner
        if !ordner { p.allowedContentTypes = [.image] }
        if p.runModal() == .OK { dann(p.urls) }
    }
    func fallenlassen(_ us: [URL]) -> Bool {
        guard blatt == nil, telefon != nil, !us.isEmpty else { return false }
        switch seite {
        case .musik: aufspielenStart(us, .musik)
        case .buecher: aufspielenStart(us, .buch)
        case .karten: ticketStart(us)
        default: return false
        }
        return true
    }
    func aufspielenStart(_ us: [URL], _ art: Art) {
        guard let t = telefon else { return }
        let g = Griff(); griff = g; blatt = .laeuft(tx("Ansehen", "Reading"))
        Task {
            let plan = await planen(us, art)
            let aus = plan.geschuetzt == 0 ? "" : tx("\(plan.geschuetzt) mit Kopierschutz ausgelassen", "\(plan.geschuetzt) copy-protected, skipped")
            if plan.stuecke.isEmpty { blatt = .meldung(tx("Nichts dabei", "Nothing to add"), aus.isEmpty ? tx("Keine Musikdateien gefunden", "No audio files found") : aus); return }
            do {
                try await aufspielen(plan, t, griff: g) { s in Task { @MainActor in if self.griff === g, case .meldung = self.blatt { return }; self.blatt = .stand(s) } }
                fertig(aus)
            } catch { blatt = .meldung(g.abgebrochen ? tx("Abgebrochen", "Cancelled") : tx("Nicht geklappt", "Did not work"), g.abgebrochen ? "" : (error as? Fehler)?.text ?? ""); laden() }
        }
    }

    func ticketStart(_ us: [URL]) {
        guard let u = us.first, let b = NSImage(contentsOf: u) else { blatt = .meldung(tx("Kein Bild", "Not an image"), ""); return }
        ticket(b)
    }
    /// Bahn-Codes gehen als Bild ans Telefon (Name und Ablauf stehen im Code), jede andere Karte bekommt hier ihren Namen.
    func ticket(_ bild: NSImage) {
        guard let t = telefon, let cg = bild.cgImage(forProposedRect: nil, context: nil, hints: nil) else { return }
        blatt = .laeuft(tx("Ansehen", "Reading"))
        Task {
            let k = await Task.detached { ticketLesen(cg) }.value
            guard k.code else { blatt = .meldung(tx("Kein Code auf dem Bild", "No code in the image"), ""); return }
            if let karte = k.karte, !karte.bahn { karteNennen(karte); return }
            if let b = k.bis, b < Date() { blatt = .meldung(tx("Abgelaufen", "Expired"), tx("am ", "on ") + datum(b)); return }
            if let f = await bildSenden(cg, k, t) { blatt = .meldung(tx("Nicht geklappt", "Did not work"), f) } else { fertig("") }
        }
    }
    private func bildSenden(_ cg: CGImage, _ k: Ticket, _ t: Telefon) async -> String? {
        guard let png = NSBitmapImageRep(cgImage: cg).representation(using: .png, properties: [:]) else { return tx("Bild nicht lesbar", "Image not readable") }
        let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("kuckuck-\(UUID().uuidString).png")
        do { try png.write(to: tmp) } catch { return tx("Bild nicht lesbar", "Image not readable") }
        if let f = await ablegen(tmp, k.bis != nil ? "Deutschlandticket.png" : "Ticket.png", t) { return f }
        if let b = k.bis { UserDefaults.standard.set(b, forKey: "ticketBis") }
        return nil
    }
    /// Nach Download legen und „Tickets“ oeffnen, das neue Dateien dabei uebernimmt. Die oertliche Datei verschwindet immer.
    private func ablegen(_ datei: URL, _ name: String, _ t: Telefon) async -> String? {
        defer { try? FileManager.default.removeItem(at: datei) }
        do { try await t.senden(datei, nach: "/sdcard/Download/" + name, griff: Griff()) { _ in } } catch { return (error as? Fehler)?.text ?? tx("Nicht angekommen", "Did not arrive") }
        // frisch oeffnen: „Tickets“ sieht nur nach neuen Dateien, wenn es in den Vordergrund kommt, nicht wenn es dort schon ist oder das Telefon schlaeft
        if await t.sh("input keyevent 224; wm dismiss-keyguard; sleep 1; am start --activity-clear-task -n de.schlenstedt.mp02.tickets/.MainActivity 2>&1").text.contains("Error") { return tx("Die App „Tickets“ fehlt auf dem Telefon", "The Tickets app is missing on the phone") }
        // uebernommen ist die Datei erst, wenn sie aus Download verschwunden ist
        let weg = await t.sh("i=0; while [ -e \(q("/sdcard/Download/" + name)) ] && [ $i -lt 30 ]; do sleep 0.5; i=$((i+1)); done; [ ! -e \(q("/sdcard/Download/" + name)) ]").code == 0
        return weg ? nil : tx("Bitte am Telefon einmal „Tickets“ öffnen", "Please open Tickets on the phone once")
    }
    func karteNennen(_ k: Karte) {
        blatt = .formular(Formular(felder: [tx("Name der Karte", "Name of the card")], werte: [""], geheim: nil) { w in self.karteSenden(k, w[0]) })
    }
    func karteTippen() {
        blatt = .formular(Formular(felder: [tx("Name der Karte", "Name of the card"), tx("Nummer unter dem Strichcode", "Number below the barcode")], werte: ["", ""], geheim: nil) { w in
            guard !w[1].isEmpty else { return }
            if let k = Karte(nummer: w[1]) { self.karteSenden(k, w[0]) } else { self.blatt = .meldung(tx("Nicht geklappt", "Did not work"), tx("Diese Nummer passt in keinen Strichcode", "This number fits no barcode")) }
        })
    }
    private func karteSenden(_ k: Karte, _ name: String) {
        let n = name.trimmingCharacters(in: .whitespaces); guard !n.isEmpty else { return }
        arbeit(tx("Senden", "Sending")) { t in
            // aeltere Fassungen von „Tickets“ zeichnen unbekannte Arten als QR-Code, das liest keine Kasse
            if k.neueArt, await t.ticketsFassung() < 2 { return tx("Erst „Tickets“ am Telefon erneuern", "Update Tickets on the phone first") }
            guard let d = try? await k.pkpass(n) else { return tx("Karte nicht angelegt", "Could not create the card") }
            return await self.ablegen(d, "kuckuck-karte.pkpass", t)
        }
    }
    func einfuegen() { if seite == .karten, blatt == nil, telefon != nil, let b = NSImage(pasteboard: .general) { ticket(b) } }

    // ---------- Podcasts und Radio ----------

    func podcastNeu() {
        blatt = .formular(Formular(felder: [tx("Name oder Adresse", "Name or address")], werte: [""], geheim: nil) { w in
            guard !w[0].isEmpty else { return }
            self.blatt = .laeuft(tx("Suchen", "Searching"))
            Task {
                do {
                    let r = try await Sendungen.suchen(w[0])
                    if r.isEmpty { self.blatt = .meldung(tx("Nichts gefunden", "Nothing found"), ""); return }
                    self.blatt = .auswahl(r.map { s in Zeile(text: s.name, tun: { self.dazu(s) }) })
                } catch { self.blatt = .meldung(tx("Nicht geklappt", "Did not work"), tx("Adresse nicht erreichbar", "Address not reachable")) }
            }
        })
    }
    func senderNeu() {
        blatt = .formular(Formular(felder: ["Name", tx("Adresse", "Address")], werte: ["", ""], geheim: nil) { w in
            guard !w[0].isEmpty, !w[1].isEmpty else { return }
            self.blatt = .laeuft(tx("Ansehen", "Reading"))
            Task { if let a = await Sendungen.strom(w[1]) { self.dazu(Sendung(name: w[0], adresse: a, radio: true)) } else { self.blatt = .meldung(tx("Nicht geklappt", "Did not work"), tx("Das ist keine Senderadresse", "Not a station address")) } }
        })
    }
    private func dazu(_ s: Sendung) { arbeit(tx("Eintragen", "Adding")) { await Sendungen.dazu(s, $0) ? nil : tx("Nicht angekommen", "Did not arrive") } }

    // ---------- Zugaenge: nur ans Telefon, nichts davon bleibt auf dem Mac ----------

    /// Namen der Netze, die der Mac kennt. Ohne Passwoerter, darum fragt macOS nicht nach.
    func bekannteNetze() async -> [String] {
        let z = await lauf("/usr/sbin/networksetup", ["-listallhardwareports"]).text.components(separatedBy: "\n")
        guard let i = z.firstIndex(where: { $0.contains("Wi-Fi") }), z.indices.contains(i + 1), let g = z[i + 1].split(separator: " ").last else { return [] }
        return await lauf("/usr/sbin/networksetup", ["-listpreferredwirelessnetworks", String(g)]).text.split(separator: "\n").dropFirst().map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    }
    func wlan(_ name: String) {
        blatt = .formular(Formular(felder: [tx("Netz", "Network"), tx("Passwort", "Password")], werte: [name, ""], geheim: 1) { w in
            guard !w[0].isEmpty, !w[1].isEmpty else { return }
            guard (8...63).contains(w[1].utf8.count) else { self.blatt = .meldung(tx("Nicht geklappt", "Did not work"), tx("Ein WLAN-Passwort hat 8 bis 63 Zeichen", "Wi-Fi passwords have 8 to 63 characters")); return }
            self.arbeit(tx("Senden", "Sending")) { await $0.wlan(name: w[0], passwort: w[1]) ? nil : tx("Das Telefon hat es nicht angenommen", "The phone did not accept it") }
        })
    }
    func kalender() {
        blatt = .formular(Formular(felder: ["Apple-ID", tx("App-Passwort", "App password")], werte: ["", ""], geheim: 1) { w in
            guard !w[0].isEmpty, !w[1].isEmpty else { return }
            self.arbeit(tx("Senden", "Sending")) { await $0.kalender(id: w[0], passwort: w[1]) ? nil : tx("Der Kalender hat es nicht angenommen", "The calendar did not accept it") }
        })
    }
    func anki() {
        guard let t = telefon else { return }
        Task {
            guard await t.ankiOffen() else { blatt = .meldung(tx("Anmeldung öffnen", "Open the login"), tx("Am Telefon in AnkiDroid", "On the phone in AnkiDroid")); return }
            blatt = .formular(Formular(felder: ["E-Mail", tx("Passwort", "Password")], werte: ["", ""], geheim: 1) { w in
                guard !w[0].isEmpty, !w[1].isEmpty else { return }
                self.arbeit(tx("Senden", "Sending")) { await $0.anki(mail: w[0], passwort: w[1]) }
            })
        }
    }
    func bahn() {
        guard let t = telefon else { return }
        blatt = .laeuft(tx("Ansehen", "Reading"))
        Task {
            if let f = await t.bahn() { blatt = .meldung(tx("Anmeldung öffnen", "Open the login"), f); return }
            blatt = .formular(Formular(felder: ["E-Mail", tx("Passwort", "Password")], werte: ["", ""], geheim: 1) { w in
                guard !w[0].isEmpty, !w[1].isEmpty else { return }
                self.arbeit(tx("Senden", "Sending")) { await $0.bahn(mail: w[0], passwort: w[1]) }
            })
        }
    }
}

// ---------- Ansicht ----------

/// Die Schrift bleibt immer gleich gross, nur die Farbe wechselt: weiss unter Maus oder Auswahl, sonst grau.
struct ZeileSicht: View {
    var z: Zeile; var an: Bool
    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 16) {
            Text(z.text).font(schrift(z.leise ? klein : gross)).truncationMode(.tail)
            Spacer(minLength: 0)
            Text(z.rechts).font(schrift(klein)).fixedSize()
        }.lineLimit(1).foregroundColor(an ? .white : leise).frame(height: z.leise ? 38 : 58).contentShape(Rectangle())
    }
}

struct FormularSicht: View {
    @State var f: Formular; @FocusState var feld: Int?
    var body: some View {
        VStack(alignment: .leading, spacing: 26) {
            ForEach(f.felder.indices, id: \.self) { i in
                VStack(alignment: .leading, spacing: 6) {
                    Group { if f.geheim == i { SecureField("", text: $f.werte[i]) } else { TextField("", text: $f.werte[i]) } }
                        .textFieldStyle(.plain).font(schrift(gross)).foregroundColor(feld == i ? .white : leise).tint(.white)
                        .focused($feld, equals: i).frame(height: 50).accessibilityLabel(f.felder[i])
                        .onSubmit { if i + 1 < f.felder.count { feld = i + 1 } else { f.senden(f.werte) } }
                    Rectangle().fill(feld == i ? .white : leise).frame(height: 1)
                    Text(f.felder[i]).font(schrift(klein)).foregroundColor(leise)
                }
            }
        }.onAppear { feld = f.werte.firstIndex(of: "") ?? 0 }
    }
}

struct Hauptsicht: View {
    @ObservedObject var m: Modell
    var ohne: [Zeile] {
        m.lage == .nichtErlaubt ? [Zeile(text: tx("Zulassen", "Allow")), Zeile(text: tx("Die Frage steht auf dem Telefon", "The question is on the phone"), leise: true)]
            : [Zeile(text: tx("Telefon anschließen", "Connect the phone")), Zeile(text: tx("mit dem Kabel, USB-Debugging an", "by cable, USB debugging on"), leise: true)]
    }
    var fragt: Bool { if case .frage = m.blatt { return true }; return false }
    var beschaeftigt: Bool { switch m.blatt { case .laeuft, .stand: return true; default: return false } }
    var body: some View {
        ZStack(alignment: .topLeading) {
            (fragt ? grau : grund).ignoresSafeArea()
            if m.telefon != nil, !beschaeftigt, m.weg.count > 1 || m.blatt != nil {
                Button { m.zurueck() } label: { Path { p in p.move(to: CGPoint(x: 8, y: 0)); p.addLine(to: CGPoint(x: 0, y: 8)); p.addLine(to: CGPoint(x: 8, y: 16)) }.stroke(leise, lineWidth: 1.5).frame(width: 8, height: 16).padding(10).contentShape(Rectangle()) }
                    .buttonStyle(.plain).focusable(false).accessibilityLabel(tx("Zurück", "Back")).offset(x: 10, y: 91)
            }
            VStack(alignment: .leading, spacing: 0) {
                if m.telefon == nil { liste(ohne) }
                else if case .formular(let f) = m.blatt { FormularSicht(f: f) }
                else if case .stand(let s) = m.blatt {
                    ZeileSicht(z: Zeile(text: s.titel, rechts: "\(s.nr)/\(s.von)"), an: true)
                    GeometryReader { g in ZStack(alignment: .leading) { Rectangle().fill(leise).frame(height: 1); Rectangle().fill(.white).frame(width: g.size.width * s.anteil, height: 3) }.frame(height: 3) }.frame(height: 3).padding(.vertical, 14)
                    ZeileSicht(z: m.zeilen[0], an: false).onTapGesture { m.druecken() }
                }
                else if case .frage(let t, _) = m.blatt { Text(t).font(schrift(klein)).foregroundColor(.white).lineLimit(2).padding(.bottom, 10); liste(m.zeilen) }
                else { liste(m.zeilen) }
            }.padding(.horizontal, kante).padding(.top, 76)
        }
        .frame(width: 520, height: 400).ignoresSafeArea()
        .onDrop(of: [.fileURL], isTargeted: nil) { ps in
            Task { @MainActor in
                var us: [URL] = []
                for p in ps { if let u = await withCheckedContinuation({ (c: CheckedContinuation<URL?, Never>) in _ = p.loadObject(ofClass: URL.self) { u, _ in c.resume(returning: u) } }) { us.append(u) } }
                _ = m.fallenlassen(us)
            }
            return true
        }
    }
    func liste(_ z: [Zeile]) -> some View {
        ScrollViewReader { r in ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(z.indices, id: \.self) { i in
                    ZeileSicht(z: z[i], an: i == min(m.wahl, z.count - 1)).id(i)
                        .onHover { if $0, z[i].tun != nil { m.wahl = i } }
                        .onTapGesture { if z[i].tun != nil { m.wahl = i; m.druecken() } }
                        .accessibilityAddTraits(z[i].tun != nil ? .isButton : [])
                }
            }
        }.onChange(of: m.wahl) { _, n in r.scrollTo(n) } }
    }
}

@main @MainActor final class App: NSObject, NSApplicationDelegate {
    static let m = Modell(), selbst = App(); var fenster: NSWindow!
    static func main() {
        if let f = Bundle.main.url(forResource: "noto_sans_display", withExtension: "ttf") { CTFontManagerRegisterFontsForURL(f as CFURL, .process, nil) }
        #if PROBE
        if CommandLine.arguments.count > 2 { Task { await probe(Array(CommandLine.arguments.dropFirst())); exit(0) }; NSApplication.shared.setActivationPolicy(.accessory); selbst.bauen(zeigen: false); NSApplication.shared.run(); return }
        #endif
        NSApplication.shared.delegate = selbst; NSApplication.shared.setActivationPolicy(.regular); NSApplication.shared.run()
    }
    func bauen(zeigen: Bool) {
        fenster = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 520, height: 400), styleMask: [.titled, .closable, .miniaturizable, .fullSizeContentView], backing: .buffered, defer: false)
        fenster.titlebarAppearsTransparent = true; fenster.titleVisibility = .hidden; fenster.title = "kuckuck"
        fenster.appearance = NSAppearance(named: .darkAqua); fenster.isReleasedWhenClosed = false; fenster.isMovableByWindowBackground = true
        let v = NSHostingView(rootView: Hauptsicht(m: Self.m)); v.safeAreaRegions = []; fenster.contentView = v; fenster.center()
        if zeigen { fenster.makeKeyAndOrderFront(nil); NSApp.activate(ignoringOtherApps: true) }
    }
    func applicationDidFinishLaunching(_ n: Notification) {
        let leiste = NSMenu(), a = NSMenuItem(), b = NSMenuItem(); leiste.addItem(a); leiste.addItem(b)
        a.submenu = NSMenu(); a.submenu!.addItem(withTitle: tx("kuckuck beenden", "Quit kuckuck"), action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
        b.submenu = NSMenu(title: tx("Bearbeiten", "Edit"))
        for (t, s, k) in [(tx("Ausschneiden", "Cut"), #selector(NSText.cut(_:)), "x"), (tx("Kopieren", "Copy"), #selector(NSText.copy(_:)), "c"), (tx("Einsetzen", "Paste"), #selector(NSText.paste(_:)), "v"), (tx("Alles auswählen", "Select all"), #selector(NSText.selectAll(_:)), "a")] { b.submenu!.addItem(withTitle: t, action: s, keyEquivalent: k) }
        NSApp.mainMenu = leiste
        bauen(zeigen: true); Self.m.wachen()
        NSEvent.addLocalMonitorForEvents(matching: .keyDown) { e in
            let m = Self.m; var formular = false; if case .formular = m.blatt { formular = true }
            if e.keyCode == 53 { m.zurueck(); return nil }
            if formular || e.window !== self.fenster { return e }
            if e.modifierFlags.contains(.command) { if e.charactersIgnoringModifiers == "v" { m.einfuegen(); return nil }; return e }
            switch e.keyCode { case 125: m.bewegen(1); case 126: m.bewegen(-1); case 36, 76, 124: m.druecken(); case 123: m.zurueck(); default: return e }
            return nil
        }
    }
    func applicationShouldTerminateAfterLastWindowClosed(_ s: NSApplication) -> Bool { true }
}
