import AppKit
import Compression
import Vision

/// Bildschirmfoto eines Tickets pruefen, bevor es aufs Telefon geht: Ist ein Code darauf, und bis wann gilt er?
/// Die Auswertung folgt tickets/…/Uic.java und Fcb.java; hier nur, was fuer das Deutschlandticket noetig ist.
struct Ticket { var code: Bool; var bis: Date? }

func ticketLesen(_ bild: CGImage) -> Ticket {
    let r = VNDetectBarcodesRequest(); r.symbologies = [.aztec, .qr, .pdf417, .code128]
    try? VNImageRequestHandler(cgImage: bild).perform([r])
    let codes = r.results ?? [] // payloadData ist bei Aztec noch nicht entschluesselt, der Text dagegen Byte fuer Byte richtig
    for c in codes { if let d = c.payloadStringValue?.data(using: .isoLatin1), let b = gueltigBis([UInt8](d)) { return Ticket(code: true, bis: b) } }
    return Ticket(code: !codes.isEmpty, bis: nil)
}

func gueltigBis(_ b: [UInt8]) -> Date? {
    guard b.count > 90, b.starts(with: Array("#UT".utf8)) else { return nil }
    let kopf = (b[3] == 0x30 && b[4] == 0x32 ? 14 + 64 : 14 + 50) + 4 + 2 // Kopf, Unterschrift, Laenge, zlib-Kennung
    let quelle = Array(b[kopf...]); var ziel = [UInt8](repeating: 0, count: 65536)
    let n = compression_decode_buffer(&ziel, ziel.count, quelle, quelle.count, nil, COMPRESSION_ZLIB)
    guard n > 0, let p = Data(ziel[0..<n]).range(of: Data("U_FLEX03".utf8)) else { return nil }
    guard p.upperBound + 4 < n else { return nil }
    var l = Bitleser(b: Array(ziel[(p.upperBound + 4)..<n]))
    return try? l.deutschlandticket()
}

private struct Bitleser {
    struct Ende: Error { }
    let b: [UInt8]; var i = 0
    init(b: [UInt8]) { self.b = b }
    mutating func bits(_ n: Int) throws -> Int {
        guard i >= 0, i + n <= b.count * 8 else { throw Ende() }
        var r = 0; for _ in 0..<n { r = r << 1 | Int(b[i >> 3] >> (7 - UInt8(i & 7)) & 1); i += 1 }; return r
    }
    mutating func wahl(_ n: Int) throws -> [Bool] { try (0..<n).map { _ in try bits(1) == 1 } }
    mutating func erweitert() throws { if try bits(1) == 1 { throw Ende() } }
    @discardableResult mutating func zahl(_ von: Int, _ bis: Int) throws -> Int { von + (try bits(Int.bitWidth - (bis - von).leadingZeroBitCount)) }
    mutating func laenge() throws -> Int { let n = try bits(8); return n < 128 ? n : (n & 63) << 8 | (try bits(8)) }
    mutating func ganz() throws { i += 8 * (try laenge()) }
    mutating func ia5() throws { i += 7 * (try laenge()) }

    mutating func reisender() throws {
        try erweitert(); let w = try wahl(18)
        for k in 0..<3 where w[k] { try ganz() }
        for k in 3..<6 where w[k] { try ia5() }
        if w[6] { try erweitert(); _ = try bits(2) }
        if w[7] { try ia5() }; if w[8] { try ganz() }
        if w[9] { try zahl(1901, 2155) }; if w[10] { try zahl(1, 12) }; if w[11] { try zahl(1, 31) }
        _ = try bits(1)
        if w[12] { try erweitert(); _ = try bits(3) }; if w[13] { _ = try bits(1) }
        for k in 14..<17 where w[k] { try zahl(1, 999) }
        if w[17] { for _ in 0..<(try laenge()) { let s = try wahl(4); if s[0] { try ganz() }; if s[1] { try ia5() }; if s[2] { try ganz() }; if s[3] { try ia5() } } }
    }

    mutating func deutschlandticket() throws -> Date? {
        try erweitert(); let teile = try wahl(4)
        try erweitert(); let w = try wahl(13)
        if w[0] { try zahl(1, 32000) }; if w[1] { try ia5() }; if w[2] { try zahl(1, 32000) }; if w[3] { try ia5() }
        let jahr = try zahl(2016, 2269), tag = try zahl(1, 366); try zahl(0, 1439)
        if w[4] { try ganz() }; _ = try bits(3)
        if w[5] { i += 21 }; if w[6] { try zahl(1, 3) }; if w[7] { try ia5() }; if w[8] { try ia5(); try ganz() }
        if w[9] { try ganz() }; if w[10] { try ia5() }; if w[11] { try ganz() }; if w[12] { return nil }
        if teile[0] {
            try erweitert(); let r = try wahl(3)
            if r[0] { for _ in 0..<(try laenge()) { try reisender() } }
            if r[1] { i += 14 }; if r[2] { try ganz() }
        }
        guard teile[1], try laenge() > 0 else { return nil }
        try erweitert(); if try bits(1) == 1 { return nil }; try erweitert()
        guard try bits(4) == 2, heisstDeutschlandticket() else { return nil } // 2 = Fahrkarte ohne feste Strecke
        try erweitert(); let o = try wahl(40)
        if o[0] { try ganz() }; if o[1] { try ia5() }; if o[2] { try zahl(1, 32000) }; if o[3] { try ia5() }
        if o[4] { try zahl(0, 65535) }; if o[5] { try ia5() }; if o[6] { try ganz() }; if o[7] { try ganz() }
        _ = try bits(1); if o[8] { _ = try bits(3) }
        if o[9...17].contains(true) { return nil }
        let von = o[18] ? try zahl(-367, 700) : 0
        if o[19] { try zahl(0, 1439) }; if o[20] { try zahl(-60, 60) }
        let bis = o[21] ? try zahl(-1, 500) : 0, zeit = o[22] ? try zahl(0, 1439) : 1439
        var k = Calendar(identifier: .gregorian); k.timeZone = TimeZone(identifier: "Europe/Berlin")!
        return k.date(from: DateComponents(year: jahr, month: 1, day: tag + von + bis, hour: zeit / 60, minute: zeit % 60))
    }

    func heisstDeutschlandticket() -> Bool { // Text liegt nicht auf ganzen Bytes: alle acht Verschiebungen
        (0..<8).contains { v in
            let r = (0..<(b.count - 1)).map { UInt8(truncatingIfNeeded: (Int(b[$0]) << 8 | Int(b[$0 + 1])) >> (8 - v)) }
            return String(data: Data(r), encoding: .isoLatin1)?.range(of: "Deutschland-?\\s?[Tt]icket", options: .regularExpression) != nil
        }
    }
}
