// Zeichnet das App-Symbol (die Eule aus kuckuck.svg) als Symbolsatz:  swift symbol.swift <Ordner.iconset>
// Bis 32 Pixel nur der Kopf, sonst bleibt von der Eule nichts uebrig.
import AppKit

func svg(_ px: Int) -> Data {
    let kopf = px <= 32, w = px <= 16 ? 7.0 : px <= 32 ? 5.0 : px <= 64 ? 6.0 : 4.0
    let l = "fill=\"none\" stroke=\"#f2f2ee\" stroke-width=\"\(w)\" stroke-linecap=\"round\" stroke-linejoin=\"round\"", b = l.replacingOccurrences(of: "none", with: "#000e00")
    let koerper = kopf ? "" : """
    <path \(l) d="M52 196H188"/><path \(l) d="M108 186v10M132 186v10"/><ellipse \(b) cx="120" cy="138" rx="42" ry="50"/>
    <path \(b) d="M82 116c-20 22-22 48-8 66 10-20 14-40 8-66z"/><path \(b) d="M158 116c20 22 22 48 8 66-10-20-14-40-8-66z"/>
    """
    let augen = kopf ? "" : "<circle \(l) cx=\"105\" cy=\"80\" r=\"10\"/><circle \(l) cx=\"135\" cy=\"80\" r=\"10\"/><path \(l) d=\"M115 93l5 8 5-8\"/>"
    let r = kopf ? 6.5 : 3.6, punkte = "<circle fill=\"#f2f2ee\" cx=\"105\" cy=\"80\" r=\"\(r)\"/><circle fill=\"#f2f2ee\" cx=\"135\" cy=\"80\" r=\"\(r)\"/>"
    // Raster von macOS: 1024 mit 100 Rand; ganze Eule um 120/119, nur der Kopf um 120/77
    return Data("""
    <svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 1024 1024"><rect x="100" y="100" width="824" height="824" rx="186" fill="#000e00"/>
    <g transform="translate(512 512) scale(\(kopf ? 7.6 : 3.7)) translate(-120 \(kopf ? -77 : -119))">\(koerper)<path \(b) d="M88 66l8-22 14 12h20l14-12 8 22a36 34 0 1 1-64 0z"/>\(augen)\(punkte)</g></svg>
    """.utf8)
}

let ordner = URL(fileURLWithPath: CommandLine.arguments[1])
try FileManager.default.createDirectory(at: ordner, withIntermediateDirectories: true)
for g in [16, 32, 128, 256, 512] { for f in [1, 2] {
    let px = g * f, r = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: px, pixelsHigh: px, bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: r); NSGraphicsContext.current!.imageInterpolation = .high
    NSImage(data: svg(px))!.draw(in: NSRect(x: 0, y: 0, width: px, height: px)); NSGraphicsContext.current!.flushGraphics()
    try r.representation(using: .png, properties: [:])!.write(to: ordner.appendingPathComponent("icon_\(g)x\(g)\(f == 2 ? "@2x" : "").png"))
} }
