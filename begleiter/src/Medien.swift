import AVFoundation
import Foundation

/// Musik und Hoerbuecher in die Ordnung bringen, die „Hoeren“ erwartet:
/// /sdcard/Musik/Interpret/Album/01 Titel.m4a  und  /sdcard/Hörbücher/Buch/Datei
enum Art { case musik, buch
    var ordner: String { self == .musik ? "/sdcard/Musik" : "/sdcard/H\u{f6}rb\u{fc}cher" } // zusammengesetzte Umlaute, wie in Lib.java
}

struct Stueck { var quelle: URL; var ziel: String; var wandeln: Bool; var rate: Double; var bytes: Int64 }
struct Plan { var stuecke: [Stueck] = []; var geschuetzt = 0; var bytes: Int64 { stuecke.reduce(0) { $0 + $1.bytes } } }

private let spielbar: Set = ["mp3", "m4a", "m4b", "aac", "ogg", "opus", "oga", "flac", "wav"], fremd: Set = ["aif", "aiff", "aifc", "caf"]
private let gesperrt: Set = ["m4p", "aax", "aaxc", "aa", "movpkg"]

/// macOS liefert zerlegte Umlaute; auf dem Telefon waere das ein anderer Name. Dazu Zeichen, die die Speicherkarte nicht kennt.
func name(_ s: String) -> String {
    var r = s.precomposedStringWithCanonicalMapping.map { "/\\:*?\"<>|".contains($0) || $0.isNewline || ($0.asciiValue ?? 32) < 32 ? "-" : String($0) }.joined()
    r = String(r.trimmingCharacters(in: .whitespaces).prefix(80))
    while r.hasPrefix(".") { r.removeFirst() }
    while r.hasSuffix(".") || r.hasSuffix(" ") { r.removeLast() }
    return r.isEmpty ? "-" : r
}

private struct Angaben { var titel, album, interpret, albumInterpret: String?; var nr = 0, scheibe = 0, scheiben = 0; var alac = false, sperre = false; var rate = 0.0, dauer = 0.0 }

private func angaben(_ u: URL) async -> Angaben {
    var a = Angaben(); let s = AVURLAsset(url: u)
    a.sperre = (try? await s.load(.hasProtectedContent)) ?? false
    a.dauer = ((try? await s.load(.duration)) ?? .zero).seconds; if !a.dauer.isFinite { a.dauer = 0 }
    if let t = try? await s.loadTracks(withMediaType: .audio).first, let f = try? await t.load(.formatDescriptions).first {
        a.alac = CMFormatDescriptionGetMediaSubType(f) == kAudioFormatAppleLossless
        a.rate = CMAudioFormatDescriptionGetStreamBasicDescription(f)?.pointee.mSampleRate ?? 0
    }
    func paar(_ m: AVMetadataItem) async -> (Int, Int) { // „4/14“ oder iTunes-Bytes
        if let d = try? await m.load(.dataValue), m.identifier == .iTunesMetadataTrackNumber || m.identifier == .iTunesMetadataDiscNumber, d.count >= 4 { return (Int(d[d.startIndex + 3]), d.count > 5 ? Int(d[d.startIndex + 5]) : 0) }
        let z = ((try? await m.load(.stringValue)) ?? "").split(separator: "/").map { Int($0) ?? 0 }
        return (z.first ?? 0, z.count > 1 ? z[1] : 0)
    }
    var alle: [AVMetadataItem] = []
    for f in (try? await s.load(.availableMetadataFormats)) ?? [] { alle += (try? await s.loadMetadata(for: f)) ?? [] }
    for m in alle {
        func wort() async -> String? { let t = (try? await m.load(.stringValue))?.trimmingCharacters(in: .whitespacesAndNewlines); return t?.isEmpty == false ? t : nil }
        switch m.identifier {
        case .some(.iTunesMetadataTrackNumber), .some(.id3MetadataTrackNumber): a.nr = await paar(m).0
        case .some(.iTunesMetadataDiscNumber), .some(.id3MetadataPartOfASet): (a.scheibe, a.scheiben) = await paar(m)
        case .some(.iTunesMetadataAlbumArtist), .some(.id3MetadataBand): a.albumInterpret = await wort()
        default:
            switch m.commonKey {
            case .some(.commonKeyTitle): a.titel = await wort() ?? a.titel
            case .some(.commonKeyAlbumName): a.album = await wort() ?? a.album
            case .some(.commonKeyArtist): a.interpret = await wort() ?? a.interpret
            default: break
            }
        }
    }
    return a
}

/// Alle Dateien unter den gewaehlten Ordnern: (Datei, Ordnernamen vom gewaehlten Ordner an)
private func sammeln(_ us: [URL]) -> [(URL, [String])] {
    var r: [(URL, [String])] = []
    func geh(_ u: URL, _ pfad: [String]) {
        let n = u.lastPathComponent; if n.hasPrefix(".") { return }
        var ordner: ObjCBool = false; FileManager.default.fileExists(atPath: u.path, isDirectory: &ordner)
        if ordner.boolValue && u.pathExtension.lowercased() != "movpkg" {
            for k in ((try? FileManager.default.contentsOfDirectory(at: u, includingPropertiesForKeys: nil)) ?? []).sorted(by: { $0.path.localizedStandardCompare($1.path) == .orderedAscending }) { geh(k, pfad + [n]) }
        } else { r.append((u, pfad)) }
    }
    us.forEach { geh($0, []) }
    return r
}

func planen(_ us: [URL], _ art: Art) async -> Plan {
    var plan = Plan(), da: [(URL, [String], Angaben)] = []
    for (u, pfad) in sammeln(us) {
        let e = u.pathExtension.lowercased()
        if gesperrt.contains(e) { plan.geschuetzt += 1; continue }
        guard spielbar.contains(e) || fremd.contains(e) else { continue }
        let a = await angaben(u)
        if a.sperre { plan.geschuetzt += 1; continue }
        da.append((u, pfad, a))
    }
    let gruppen = Dictionary(grouping: da) { ($0.2.album ?? "") + "\n" + $0.0.deletingLastPathComponent().path }
    var belegt = Set<String>()
    for (u, pfad, a) in da {
        let e = u.pathExtension.lowercased(), roh = u.deletingPathExtension().lastPathComponent, wandeln = a.alac || fremd.contains(e)
        let gruppe = gruppen[(a.album ?? "") + "\n" + u.deletingLastPathComponent().path]!.map(\.2)
        var teile: [String], datei = roh
        if art == .buch {
            // Ein Ordner ist ein Buch und bleibt, wie er ist; mehrere lose Dateien eines Albums werden ein Buch
            teile = pfad.isEmpty && gruppe.count > 1 && a.album != nil ? [a.album!] : pfad
        } else {
            let namen = Set(gruppe.map { $0.albumInterpret ?? $0.interpret ?? "" })
            let wer = a.albumInterpret ?? (namen.count > 1 ? tx("Verschiedene", "Various") : a.interpret) ?? (pfad.count > 1 ? pfad[pfad.count - 2] : nil)
            if let album = a.album ?? pfad.last { teile = [wer, album].compactMap { $0 } } else { teile = [] } // lose Titel liegen direkt in „Musik“
            if a.nr > 0, let t = a.titel {
                let mehrere = a.scheiben > 1 || Set(gruppe.map(\.scheibe)).count > 1
                datei = (mehrere && a.scheibe > 0 ? "\(a.scheibe)-" : "") + String(format: "%02d ", a.nr) + t
            }
        }
        let vorn = ([art.ordner] + teile.map(name)).joined(separator: "/") + "/" + name(datei), endung = "." + (wandeln ? "m4a" : e)
        var ziel = vorn + endung, n = 2
        while !belegt.insert(ziel.lowercased()).inserted { ziel = vorn + " (\(n))" + endung; n += 1 }
        plan.stuecke.append(Stueck(quelle: u, ziel: ziel, wandeln: wandeln, rate: a.rate, bytes: wandeln ? max(1, Int64(a.dauer * 36000)) : groesse(u)))
    }
    return plan
}

/// Nach AAC, etwa 256 kbit/s; Android 8 kennt weder Apple Lossless noch AIFF.
func wandeln(_ s: Stueck, griff: Griff) async throws -> URL {
    let z = FileManager.default.temporaryDirectory.appendingPathComponent("kuckuck-\(UUID().uuidString).m4a")
    func versuch(_ rate: [String]) async -> Ergebnis { await lauf("/usr/bin/afconvert", ["-f", "m4af", "-d", s.rate > 48000 ? "aac@48000" : "aac"] + rate + [s.quelle.path, z.path], frist: 7200, griff: griff) }
    var r = await versuch(["-b", "256000", "-s", "2"])
    if r.code != 0 && !griff.abgebrochen { r = await versuch([]) } // niedrige Abtastraten erlauben keine 256 kbit/s
    if r.code != 0 || griff.abgebrochen { try? FileManager.default.removeItem(at: z); throw Fehler(griff.abgebrochen ? tx("Abgebrochen", "Cancelled") : tx("Nicht umgewandelt", "Could not convert")) }
    return z
}

struct Stand: Sendable { var titel: String; var nr: Int; var von: Int; var anteil: Double }

func aufspielen(_ plan: Plan, _ t: Telefon, griff: Griff, stand: @escaping @Sendable (Stand) -> Void) async throws {
    guard let frei = await t.frei() else { throw Fehler(tx("Telefon nicht erreichbar", "Phone not reachable")) }
    if plan.bytes + 100_000_000 > frei { throw Fehler(tx("Zu wenig Platz: \(gb(plan.bytes)) nötig, \(gb(max(0, frei - 100_000_000))) frei", "Not enough space: \(gb(plan.bytes)) needed, \(gb(max(0, frei - 100_000_000))) free")) }
    let alles = Double(max(1, plan.bytes)); var fertig: Int64 = 0
    for (i, s) in plan.stuecke.enumerated() {
        let titel = ((s.ziel as NSString).deletingLastPathComponent as NSString).lastPathComponent, vorher = fertig
        @Sendable func melde(_ n: Int64) { stand(Stand(titel: titel, nr: i + 1, von: plan.stuecke.count, anteil: min(1, Double(vorher + min(n, s.bytes)) / alles))) }
        melde(0)
        let q = s.wandeln ? try await wandeln(s, griff: griff) : s.quelle
        defer { if s.wandeln { try? FileManager.default.removeItem(at: q) } }
        if griff.abgebrochen { throw Fehler(tx("Abgebrochen", "Cancelled")) }
        try await t.senden(q, nach: s.ziel, griff: griff, bytes: melde)
        fertig += s.bytes
    }
}

func gb(_ b: Int64) -> String { String(format: "%.1f GB", locale: Locale.current, Double(b) / 1e9) }

// ---------- Was schon auf dem Telefon ist ----------

struct Eintrag: Identifiable { var id: String { pfad }; var titel: String; var pfad: String }

extension Telefon {
    func alben() async -> [Eintrag] {
        let ordner = Set(await sh("find /sdcard/Musik -type f 2>/dev/null").text.split(separator: "\n").map(String.init)
            .filter { spielbar.contains(($0 as NSString).pathExtension.lowercased()) }.map { ($0 as NSString).deletingLastPathComponent })
        return ordner.filter { $0 != Art.musik.ordner }.map { Eintrag(titel: ($0 as NSString).lastPathComponent, pfad: $0) }.sorted { $0.titel.localizedStandardCompare($1.titel) == .orderedAscending }
    }
    func buecher() async -> [Eintrag] {
        await sh("ls -1 \(q(Art.buch.ordner)) 2>/dev/null").text.split(separator: "\n").map(String.init).filter { !$0.hasPrefix(".") && !$0.hasSuffix(".teil") }
            .map { Eintrag(titel: spielbar.contains(($0 as NSString).pathExtension.lowercased()) ? ($0 as NSString).deletingPathExtension : $0, pfad: Art.buch.ordner + "/" + $0) }
            .sorted { $0.titel.localizedStandardCompare($1.titel) == .orderedAscending }
    }
    /// Nur nach Rueckfrage gerufen. Beim Album nur die Dateien dieses Ordners, nie Unterordner (das waeren andere Alben).
    func loeschen(_ e: Eintrag, _ art: Art) async -> Bool {
        guard e.pfad.hasPrefix(art.ordner + "/"), e.pfad.count > art.ordner.count + 1, !e.pfad.split(separator: "/").contains("..") else { return false }
        if art == .buch { return await sh("rm -rf \(q(e.pfad)); [ ! -e \(q(e.pfad)) ]").code == 0 }
        return await sh("find \(q(e.pfad)) -maxdepth 1 -type f -delete; r=$?; rmdir \(q(e.pfad)) \(q((e.pfad as NSString).deletingLastPathComponent)) 2>/dev/null; exit $r").code == 0
    }
}
