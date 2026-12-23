import Foundation

/// Podcasts (feeds.txt) und Radiosender (radio.txt) fuer „Hoeren“. Der Name eines Podcasts steht als Kommentar ueber seiner Adresse.
struct Sendung { var name: String; var adresse: String; var radio: Bool }

enum Sendungen {
    static let feeds = "/sdcard/Podcasts/feeds.txt", radio = "/sdcard/Podcasts/radio.txt"
    // wie in Lib.java: „Hoeren“ legt sie nur an, solange die Datei fehlt
    static let anfang = "# Name | Adresse – eine Zeile pro Sender\nDeutschlandfunk | https://st01.sslstream.dlf.de/dlf/01/high/aac/stream.aac\nDeutschlandfunk Kultur | https://st02.sslstream.dlf.de/dlf/02/high/aac/stream.aac\nMDR Kultur | https://mdr-284310-0.sslcast.mdr.de/mdr/284310/0/mp3/high/stream.mp3\n"

    static func lesen(_ t: Telefon) async -> [Sendung]? {
        guard let f = await t.lesen(feeds), let r = await t.lesen(radio) else { return nil }
        var aus: [Sendung] = [], vorher = ""
        for z in zeilen(f) {
            if z.hasPrefix("http") { aus.append(Sendung(name: vorher.hasPrefix("# ") ? String(vorher.dropFirst(2)) : URL(string: z)?.host ?? z, adresse: z, radio: false)) }
            vorher = z.hasPrefix("# ") && !z.contains("Feed-Adresse") ? z : ""
        }
        for z in zeilen(r) where !z.hasPrefix("#") { if let s = sender(z) { aus.append(s) } }
        return aus
    }
    static func zeilen(_ s: String) -> [String] { s.split(separator: "\n", omittingEmptySubsequences: false).map { $0.trimmingCharacters(in: .whitespaces) } }
    static func sender(_ z: String) -> Sendung? {
        guard let k = z.firstIndex(of: "|"), k > z.startIndex else { return nil }
        return Sendung(name: z[..<k].trimmingCharacters(in: .whitespaces), adresse: z[z.index(after: k)...].trimmingCharacters(in: .whitespaces), radio: true)
    }

    static func dazu(_ s: Sendung, _ t: Telefon) async -> Bool {
        let pfad = s.radio ? radio : feeds
        guard var alt = await t.lesen(pfad) else { return false }
        let n = s.name.replacingOccurrences(of: "|", with: "-").split(whereSeparator: \.isNewline).joined(separator: " ")
        if alt.isEmpty && s.radio { alt = anfang }
        if zeilen(alt).contains(where: { s.radio ? sender($0)?.adresse == s.adresse : $0 == s.adresse }) { return true }
        if !alt.isEmpty && !alt.hasSuffix("\n") { alt += "\n" }
        return await t.schreiben(pfad, alt + (s.radio ? "\(n) | \(s.adresse)\n" : "# \(n)\n\(s.adresse)\n"))
    }

    static func weg(_ s: Sendung, _ t: Telefon) async -> Bool {
        let pfad = s.radio ? radio : feeds
        guard let alt = await t.lesen(pfad), !alt.isEmpty else { return false }
        var z = alt.components(separatedBy: "\n")
        guard let i = z.firstIndex(where: { let x = $0.trimmingCharacters(in: .whitespaces); return s.radio ? !x.hasPrefix("#") && sender(x)?.adresse == s.adresse && sender(x)?.name == s.name : x == s.adresse }) else { return false }
        z.remove(at: i)
        if !s.radio, i > 0, z[i - 1].trimmingCharacters(in: .whitespaces) == "# " + s.name { z.remove(at: i - 1) }
        return await t.schreiben(pfad, z.joined(separator: "\n"))
    }

    // ---------- Suche ----------

    /// Name (Suche im Verzeichnis von Apple), Link aus Apple Podcasts oder Feed-Adresse.
    static func suchen(_ eingabe: String) async throws -> [Sendung] {
        let e = eingabe.trimmingCharacters(in: .whitespacesAndNewlines)
        func apple(_ pfad: String, _ q: [URLQueryItem]) async throws -> [Sendung] {
            var c = URLComponents(string: "https://itunes.apple.com/" + pfad)!; c.queryItems = q + [.init(name: "country", value: Locale.current.region?.identifier ?? "DE")]
            let j = try JSONSerialization.jsonObject(with: try await holen(c.url!)) as? [String: Any]
            return (j?["results"] as? [[String: Any]] ?? []).compactMap { r in (r["feedUrl"] as? String).map { Sendung(name: r["collectionName"] as? String ?? $0, adresse: $0, radio: false) } }
        }
        guard e.lowercased().hasPrefix("http") else {
            return try await apple("search", [.init(name: "media", value: "podcast"), .init(name: "limit", value: "8"), .init(name: "term", value: e)])
        }
        if e.contains("podcasts.apple.com"), let r = e.range(of: "id[0-9]+", options: .regularExpression) { return try await apple("lookup", [.init(name: "id", value: String(e[r].dropFirst(2)))]) }
        guard let u = URL(string: e) else { return [] }
        let l = Titelleser(); let x = XMLParser(data: try await holen(u)); x.delegate = l; x.parse()
        return l.rss ? [Sendung(name: l.titel.isEmpty ? u.host ?? e : l.titel, adresse: e, radio: false)] : []
    }

    /// Wiedergabelisten (.m3u, .pls) aufloesen: „Hoeren“ braucht die Adresse des Stroms selbst.
    static func strom(_ eingabe: String) async -> String? {
        let e = eingabe.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let u = URL(string: e), ["http", "https"].contains(u.scheme?.lowercased()), u.host != nil else { return nil }
        guard ["m3u", "pls"].contains(u.pathExtension.lowercased()) else { return e }
        guard let d = try? await holen(u) else { return nil }
        return String(decoding: d, as: UTF8.self).split(whereSeparator: \.isNewline).compactMap { z in z.range(of: "https?://\\S+", options: .regularExpression).map { String(z[$0]) } }.first
    }

    private static func holen(_ u: URL) async throws -> Data {
        var r = URLRequest(url: u, timeoutInterval: 20); r.setValue("kuckuck", forHTTPHeaderField: "User-Agent")
        let (d, a) = try await URLSession.shared.data(for: r)
        guard (a as? HTTPURLResponse)?.statusCode == 200 else { throw Fehler(tx("Nicht erreichbar", "Not reachable")) }
        return d
    }

    private final class Titelleser: NSObject, XMLParserDelegate {
        var rss = false, titel = ""; private var pfad: [String] = []
        func parser(_ p: XMLParser, didStartElement e: String, namespaceURI: String?, qualifiedName: String?, attributes: [String: String]) { pfad.append(e); if e == "rss" { rss = true }; if e == "item" { p.abortParsing() } }
        func parser(_ p: XMLParser, didEndElement e: String, namespaceURI: String?, qualifiedName: String?) { pfad.removeLast() }
        func parser(_ p: XMLParser, foundCharacters s: String) { if pfad == ["rss", "channel", "title"] { titel += s.trimmingCharacters(in: .newlines) } }
        func parser(_ p: XMLParser, foundCDATA d: Data) { if pfad == ["rss", "channel", "title"] { titel += String(decoding: d, as: UTF8.self) } }
    }
}
