package de.schlenstedt.mp02.karte;

import java.util.List;

/**
 * Fuehrung zu Fuss: wie weit man auf dem Weg schon ist. Jeder Standort wird auf die Linie des Wegs gelotet, nicht auf ihre
 * Stuetzpunkte (auf gerader Strasse liegen die bis zu 300 m auseinander). Daraus ergeben sich der naechste Schritt, auch wenn
 * eine Ecke im weiten Bogen verpasst wurde, die Strecke bis dorthin und ob man vom Weg abgekommen ist.
 * Ohne Android-Klassen, damit es sich am Rechner pruefen laesst.
 */
final class Fuehrung {
    static final double ECKE = 20;        // so weit vor der Ecke gilt sie als erreicht
    static final double SPRUNG = 100;     // so weit auf einmal voran: erst glauben, wenn der naechste Standort es bestaetigt
    static final int ABSEITS_NOETIG = 3;  // so viele Standorte hintereinander neben dem Weg

    private final double[] x, y, bis;     // Punkte in Metern, Strecke vom Start bis zu jedem Punkt
    private final double fx;
    static final double FY = 110540;
    private final double[] ort;           // Strecke vom Start bis zu jedem Schritt
    private double auf, sprung = -1;      // zuletzt geglaubte Strecke; angekuendigter Sprung
    private int daneben;
    private boolean aufWeg;
    int schritt;

    /** weg: {Breite, Laenge}; schritte: Orte der Schritte in der Reihenfolge des Wegs. */
    Fuehrung(List<double[]> weg, List<double[]> schritte) {
        int n = weg.size();
        fx = Math.cos(Math.toRadians(weg.get(0)[0])) * 111320;
        x = new double[n]; y = new double[n]; bis = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = weg.get(i)[1] * fx; y[i] = weg.get(i)[0] * FY;
            if (i > 0) bis[i] = bis[i - 1] + Math.hypot(x[i] - x[i - 1], y[i] - y[i - 1]);
        }
        ort = new double[schritte.size()];
        double ab = 0;
        for (int i = 0; i < ort.length; i++) {
            if (i == ort.length - 1) { ort[i] = bis[n - 1]; break; }
            double[] l = lot(schritte.get(i)[0], schritte.get(i)[1], ab, 1);
            ab = ort[i] = Math.max(ab, l[0]);
        }
        schritt = ort.length > 1 ? 1 : 0;
    }

    /** {Strecke vom Start, Abstand}: die naechste Stelle des Wegs ab der Strecke „ab“. Fuehrt der Weg mehrmals fast gleich nah
     *  vorbei (hin und zurueck auf derselben Strasse), gilt die Stelle, die von „ab“ aus als naechste kommt. */
    private double[] lot(double lat, double lon, double ab, double spiel) {
        double px = lon * fx, py = lat * FY, min = Double.MAX_VALUE;
        int n = x.length;
        double[] s = new double[Math.max(1, n - 1)], d = new double[s.length];
        for (int i = 0; i + 1 < n; i++) {
            double dx = x[i + 1] - x[i], dy = y[i + 1] - y[i], l2 = dx * dx + dy * dy;
            double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - x[i]) * dx + (py - y[i]) * dy) / l2));
            s[i] = bis[i] + t * Math.sqrt(l2);
            d[i] = Math.hypot(px - x[i] - t * dx, py - y[i] - t * dy);
            min = Math.min(min, d[i]);
        }
        if (n < 2) return new double[]{0, Math.hypot(px - x[0], py - y[0])};
        int best = -1;
        for (int i = 0; i + 1 < n; i++)
            if (d[i] <= min + spiel && (best < 0 || fern(s[i] - ab) < fern(s[best] - ab))) best = i;
        return new double[]{s[best], d[best]};
    }

    /** Man geht eher weiter als zurueck: nach der Wende zaehlt so der Rueckweg und nicht noch einmal der Hinweg. */
    private static double fern(double d) { return d < 0 ? -2 * d : d; }

    /** Wie weit neben dem Weg noch als auf dem Weg gilt: je ungenauer der Standort, desto mehr. */
    static double korridor(double genau) { return Math.max(40, Math.min(80, 20 + 2 * genau)); }

    /** Neuer Standort, genau = gemeldete Genauigkeit in Metern. true = ein neuer Schritt ist dran. */
    boolean standort(double lat, double lon, double genau) {
        double[] l = lot(lat, lon, auf, 15);
        aufWeg = l[1] <= korridor(genau);
        if (!aufWeg) { daneben++; sprung = -1; return false; }
        daneben = 0;
        if (l[0] > auf + SPRUNG && (sprung < 0 || Math.abs(l[0] - sprung) > SPRUNG)) { sprung = l[0]; return false; }
        sprung = -1;
        auf = l[0];
        int vorher = schritt;
        while (schritt < ort.length - 1 && auf >= ort[schritt] - ECKE) schritt++;
        return schritt != vorher;
    }

    /** {Strecke vom Start, Abstand} fuer eine beliebige Stelle; auch aus einem anderen Thread. */
    double[] stelle(double lat, double lon) { return lot(lat, lon, 0, 1); }

    /** So weit ist man auf dem Weg schon. */
    double gefahren() { return auf; }

    boolean abgekommen() { return daneben >= ABSEITS_NOETIG; }

    /** Strecke auf dem Weg bis zum naechsten Schritt; -1 = gerade nicht auf dem Weg. */
    double bisSchritt() { return aufWeg ? Math.max(0, ort[schritt] - auf) : -1; }

    /** Strecke auf dem Weg bis zum Ziel ab dem naechsten Schritt. */
    double abSchritt() { return bis[bis.length - 1] - ort[schritt]; }

    /** Punkt des Wegs, der als naechster kommt: alles davor ist schon gefahren. */
    int voraus() { int i = 1; while (i < bis.length - 1 && bis[i] <= auf) i++; return Math.min(i, bis.length - 1); }

    /** Himmelsrichtung des Wegs auf den naechsten Metern; NaN = gerade nicht auf dem Weg. */
    double richtung(double meter) {
        if (!aufWeg || bis.length < 2) return Double.NaN;
        int i = voraus(), j = i;
        while (j < bis.length - 1 && bis[j] < auf + meter) j++;
        double t = bis[i] == bis[i - 1] ? 0 : (auf - bis[i - 1]) / (bis[i] - bis[i - 1]);
        double dx = x[j] - x[i - 1] - t * (x[i] - x[i - 1]), dy = y[j] - y[i - 1] - t * (y[i] - y[i - 1]);
        return Math.hypot(dx, dy) < 1 ? Double.NaN : Math.toDegrees(Math.atan2(dx, dy));
    }
}
