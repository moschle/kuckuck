package de.schlenstedt.mp02.anmeldung;

import android.content.Intent;
import android.net.Network;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.text.InputType;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.JsResult;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import de.schlenstedt.mp02.ui.Bestaetigung;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Punkt;
import de.schlenstedt.mp02.ui.WlanName;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Anmeldeseite eines WLANs (Bahn, Bibliothek, Hotel) mit Tasten bedienen.
 * Die Seite laeuft unsichtbar in der WebView des Telefons; was man dort bedienen kann, steht hier als gewoehnliche Liste.
 * Es wird nie etwas von selbst angenommen oder ausgefuellt: jeder Druck auf der Seite ist ein Druck des Nutzers, und
 * vor einem Knopf, mit dem man Nutzungsbedingungen annimmt, steht eine Rueckfrage. Nichts wird gespeichert oder protokolliert.
 * Nach jedem Schritt wird geprueft, ob das Internet geht; dann erfaehrt es Android sofort und die App schliesst sich.
 * Laesst sich eine Seite so nicht bedienen: „Seite zeigen“, dort hoch/runter von Knopf zu Knopf, 2 4 6 8 schieben den Zeiger.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final int LISTE = 0, FRAGE = 1, TEXT = 2, SEITE = 3, AUSWAHL = 4, FELD = 5, STILL = 6;
    static final Pattern BEDINGUNGEN = Pattern.compile("(?i)\\bAGBs?\\b|nutzungsbedingung|geschäftsbedingung|nutzungsordnung|benutzungsordnung|\\bterms\\b|conditions of use|acceptable use");
    static final Pattern ZUSTIMMEN = Pattern.compile("(?i)akzeptier|zustimm|stimme|einverstanden|anerkenn|annehmen|accept|agree|consent");
    /** Lehnt ab oder gilt nur Cookies, auch wenn „akzeptieren“ darin steht. */
    static final Pattern ABLEHNEN = Pattern.compile("(?i)ablehn|\\bnicht\\b|\\bohne\\b|cookie|notwendig|necessary|reject|decline|disagree|\\bnot\\b|don.t");
    /** Ein Link mit so einer Aufschrift fuehrt ins Netz, nicht zu den AGB oder zum Impressum. */
    static final Pattern HINEIN = Pattern.compile("(?i)verbinden|surfen|weiter|\\blos\\b|starten|einloggen|anmelden|internet|online|connect|continue|proceed|\\bstart\\b|log ?in|sign ?in|^ok(ay)?$");
    static final Pattern HARMLOS = Pattern.compile("(?i)ablehn|abbrech|abbruch|zurück|cookie|notwendig|sprache|schließen|menü|mehr|hilfe|reject|decline|cancel|back|close|menu|language|necessary|more|help|^(de|en|deutsch|english|x|×)$");

    int zustand = STILL;
    Punkt.Liste liste; WebView web; Zeiger zeiger; View deckel; ScrollView rolle; TextView lesen; Eingabe feld; Bestaetigung fertig;
    Network netz;
    Seite seite;
    Seite.Teil teil;             // Feld oder Auswahl in Arbeit
    Runnable beiJa;
    final java.util.ArrayDeque<String> weg = new java.util.ArrayDeque<>();   // Seiten, von denen ein Link wegfuehrte
    SslErrorHandler ssl; String sslHost, erlaubt;
    boolean vonSeite, laedt, sichtbar, offen, prueft;
    final java.util.Set<String> bestaetigt = new java.util.HashSet<>();   // Aufschriften, bei denen „AGB annehmen?“ schon bejaht wurde
    String hakenAuf;               // Seite, auf der der Nutzer den Haken bei den Bedingungen selbst gesetzt hat
    long naechstePruefung, eiligBis, geladenSeit;
    boolean frisch;                // seit dem letzten Blick hat eine Seite neu geladen
    String letzteAntwort;          // „Passwort falsch“, falls dieselbe Seite noch einmal so antwortet
    int gedrueckt;               // Taste, deren Druecken hier ankam, siehe dispatchKeyEvent
    boolean rest;                // das Loslassen der Punkt-Taste, die ein Feld beendet hat, steht noch aus
    long feldZu;
    int feldTaste, platz; String platzText;
    Seite.Teil marke;            // Teil unter dem Zeiger, null = frei geschoben
    final Handler h = new Handler();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        float k = Punkt.scale(this);
        FrameLayout root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web);
        zeiger = new Zeiger(this);
        root.addView(zeiger);
        deckel = new View(this);   // sonst schiene die helle Seite durch, waehrend die Liste hereinfaehrt
        deckel.setBackgroundColor(Punkt.BG);
        root.addView(deckel);
        liste = new Punkt.Liste(this);
        root.addView(liste);
        lesen = new TextView(this);
        lesen.setTypeface(Punkt.FONT); lesen.setTextColor(Punkt.FG);
        lesen.setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * k);
        lesen.setPadding(Punkt.ROW_X, Punkt.ROW_X, Punkt.ROW_X, Punkt.ROW_X);
        rolle = new ScrollView(this);
        rolle.setVerticalScrollBarEnabled(false);
        rolle.setBackgroundColor(Punkt.BG);
        rolle.addView(lesen);
        rolle.setVisibility(View.GONE);
        root.addView(rolle);
        feld = new Eingabe(this, "").gross();
        feld.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        feld.setVisibility(View.GONE);
        feld.setOnEditorActionListener((v, a, e) -> { if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) { feldFertig(); rest = true; } return true; });
        root.addView(feld, new FrameLayout.LayoutParams(-1, (int) (Punkt.FOCUS_H * k)));
        fertig = new Bestaetigung(this);
        root.addView(fertig);
        setContentView(root);
        einrichten();
        beginnen();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); if (seite == null && !laedt) beginnen(); }

    private void einrichten() {
        web.setFocusable(false);
        zeiger.setFocusableInTouchMode(true);
        rolle.setFocusableInTouchMode(true);
        if (android.os.Build.VERSION.SDK_INT >= 26) { zeiger.setDefaultFocusHighlightEnabled(false); rolle.setDefaultFocusHighlightEnabled(false); }   // sonst legt Android einen grauen Schleier darueber
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setGeolocationEnabled(false);
        s.setSaveFormData(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);   // manche Anmeldung laeuft ueber eine zweite Adresse
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String a = r.getUrl().getScheme();
                return !"http".equals(a) && !"https".equals(a);   // keine App von der Seite aus oeffnen (intent:, tel:, market:)
            }
            @Override public void onPageStarted(WebView v, String u, android.graphics.Bitmap f) { laedt = frisch = true; geladenSeit = SystemClock.uptimeMillis(); }
            @Override public void onPageFinished(WebView v, String u) { laedt = false; eilig(); schauen(); }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (!r.isForMainFrame()) return;
                laedt = false;
                // Nach der Anmeldung leiten manche Seiten ins Leere: erst pruefen, dann klagen
                pruefen(() -> { if (seite == null || zustand == STILL) stoerung(getString(R.string.not_there)); else liste.status(getString(R.string.not_there)); });
            }
            @Override public void onReceivedSslError(WebView v, SslErrorHandler ha, SslError e) {
                String host = Uri.parse(e.getUrl()).getHost();
                if (host != null && host.equals(erlaubt)) { ha.proceed(); return; }
                String haupt = v.getUrl() == null ? null : Uri.parse(v.getUrl()).getHost();
                if (ssl != null || (seite != null && !laedt) || (haupt != null && host != null && !host.equals(haupt) && seite != null)) { ha.cancel(); return; }
                ssl = ha; sslHost = host;
                fragen(getString(R.string.not_secure), () -> { erlaubt = sslHost; SslErrorHandler x = ssl; ssl = null; if (x != null) x.proceed(); warten(R.string.wait); });
            }
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) { finish(); return true; }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage m) { return true; }   // nichts von der Seite ins Protokoll
            @Override public boolean onJsAlert(WebView v, String u, String m, JsResult r) { r.confirm(); Punkt.toast(MainActivity.this, m); return true; }
        });
    }

    // ---------- Ablauf ----------

    void beginnen() {
        weg.clear();
        seite = null; offen = false; erlaubt = null; bestaetigt.clear(); hakenAuf = null;
        warten(R.string.wait);
        netz = Netzprobe.wlan(this);
        if (netz == null) { stoerung(getString(R.string.no_wifi)); return; }
        // Ohne das ginge die Seite ueber Mobilfunk: Android nimmt ein WLAN ohne Internet nicht als Standard
        Netzprobe.cm(this).bindProcessToNetwork(netz);
        final Network n = netz;
        new Thread(() -> {
            int e = Netzprobe.pruefe(this, n);
            for (int i = 0; i < 2 && e == Netzprobe.KEINE_ANTWORT; i++) { SystemClock.sleep(1500); e = Netzprobe.pruefe(this, n); }
            final int erg = e;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (erg == Netzprobe.OFFEN) { geht(); return; }
                if (erg == Netzprobe.KEINE_ANTWORT) { stoerung(getString(R.string.no_answer)); return; }
                laedt = true; geladenSeit = SystemClock.uptimeMillis();
                web.loadUrl(Netzprobe.adresse(this));
            });
        }).start();
    }

    void warten(int text) {
        zustand = STILL;
        liste.set(new ArrayList<>(), 0);
        liste.status(getString(text));
    }

    /** Es geht nicht weiter: der Grund als Titel, darunter „Noch einmal“ und „Beenden“. */
    void stoerung(String grund) {
        seite = null; laedt = false;
        List<Punkt.Item> l = new ArrayList<>();
        l.add(new Punkt.Item(getString(R.string.again), null, "neu"));
        l.add(new Punkt.Item(getString(R.string.quit), null, "ende"));
        liste.status("");
        liste.set(l, 0);
        liste.ueberschrift = grund;
        ansicht(LISTE);
    }

    /** Nach einem Druck auf der Seite eine halbe Minute lang alle zwei Sekunden pruefen, sonst alle 15. */
    void eilig() { eiligBis = SystemClock.uptimeMillis() + 30000; naechstePruefung = 0; }

    final Runnable takt = new Runnable() {
        @Override public void run() {
            if (!sichtbar || offen) return;
            schauen();
            long t = SystemClock.uptimeMillis();
            if (seite != null && t >= naechstePruefung) { naechstePruefung = t + (t < eiligBis ? 2000 : 15000); pruefen(null); }
            h.postDelayed(this, 700);
        }
    };

    void pruefen(Runnable sonst) {
        if (netz == null || offen) return;
        if (prueft) { if (sonst != null) h.postDelayed(() -> pruefen(sonst), 500); return; }
        prueft = true;
        final Network n = netz;
        new Thread(() -> {
            final int e = Netzprobe.pruefe(this, n);
            runOnUiThread(() -> {
                prueft = false;
                if (isDestroyed() || offen) return;
                if (e == Netzprobe.OFFEN) geht(); else if (sonst != null) sonst.run();
            });
        }).start();
    }

    /** Das Internet geht: Android nachpruefen lassen (danach laufen alle Apps und Anrufe ueber das WLAN), kurz sagen, schliessen. */
    void geht() {
        if (offen) return;
        offen = true;
        try { Netzprobe.cm(this).reportNetworkConnectivity(netz, true); } catch (Exception ignored) { }
        feld.hideKeyboard();
        web.stopLoading();
        ansicht(LISTE);
        zustand = STILL;
        fertig.zeige(getString(R.string.online));
        h.postDelayed(this::finish, 1900);
    }

    // ---------- Die Seite als Liste ----------

    void schauen() {
        if (offen || !web.isAttachedToWindow() || zustand == FRAGE && ssl != null) return;
        web.evaluateJavascript(Seite.LESEN, a -> {
            if (offen || isDestroyed()) return;
            Seite s = Seite.aus(a);
            long steht = SystemClock.uptimeMillis() - geladenSeit;
            if (s == null || (s.teile.isEmpty() && (s.text.isEmpty() || laedt || steht < (s.text.length() > 150 ? 800 : 4000)))) {   // Seiten, die sich erst aufbauen
                if (seite == null && !laedt && geladenSeit > 0 && steht > 20000 && zustand == STILL) stoerung(getString(R.string.not_there));
                return;
            }
            boolean neu = seite == null || !s.fassung.equals(seite.fassung);
            if (zustand == SEITE) { seite = s; return; }
            boolean wieder = frisch && !laedt && zustand == STILL && seite != null && s.text.equals(seite.text)
                    && letzteAntwort != null && java.util.Arrays.asList(s.text.split("\n")).contains(letzteAntwort);
            if (!laedt) frisch = false;
            if ((!neu && !wieder) || (zustand != LISTE && zustand != STILL)) return;   // waehrend einer Eingabe oder Frage nichts verschieben
            boolean andere = seite == null || !s.text.equals(seite.text);
            String antwort = andere && seite != null ? neuerSatz(seite.text, s) : wieder ? letzteAntwort : null;
            if (andere) letzteAntwort = antwort;
            seite = s;
            zeichnen(andere && zustand == STILL && antwort == null);
            if (antwort != null) liste.status(antwort);
        });
    }

    /** Antwortet dieselbe Seite mit einem Satz („Passwort falsch“), steht er in der Liste sonst nirgends: kurz als Meldung zeigen. */
    static String neuerSatz(String alt, Seite neu) {
        List<String> a = java.util.Arrays.asList(alt.split("\n")), n = java.util.Arrays.asList(neu.text.split("\n"));
        int bleibt = 0;
        for (String z : a) if (n.contains(z)) bleibt++;
        if (bleibt * 2 < a.size()) return null;   // eine andere Seite
        List<String> bedienbar = new ArrayList<>();   // neue Knoepfe und Felder stehen schon in der Liste
        for (Seite.Teil t : neu.teile) bedienbar.add(t.text);
        for (String z : n) if (z.length() > 7 && z.length() < 90 && !a.contains(z) && !bedienbar.contains(z)) return z;
        return null;
    }

    /** Bedienbares zuerst (in der Reihenfolge der Seite), dann der Text zum Lesen, dann die Links. */
    void zeichnen(boolean vonVorn) {
        if (zustand == LISTE) merken();
        String altText = platzText;
        int wo = platz;
        List<Punkt.Item> l = new ArrayList<>();
        for (Seite.Teil t : seite.teile) if (!Seite.LINK.equals(t.art)) l.add(zeile(t));
        if (!seite.text.isEmpty()) l.add(new Punkt.Item(getString(R.string.read_text), null, "text"));
        for (Seite.Teil t : seite.teile) if (Seite.LINK.equals(t.art)) l.add(zeile(t));
        l.add(new Punkt.Item(getString(R.string.show_page), null, "seite"));
        int sel = 0;
        if (!vonVorn && altText != null) {
            sel = Math.min(wo, l.size() - 1);
            if (!altText.equals(l.get(sel).text)) for (int i = 0; i < l.size(); i++) if (altText.equals(l.get(i).text)) { sel = i; break; }
        }
        liste.status("");
        // Nur eine schon sichtbare Liste auffrischen: auffrischen() liesse Rahmen und Ueberschrift einer Rueckfrage stehen
        if (vonVorn || zustand != LISTE || liste.size() == 0) liste.set(l, sel); else { int d = sel - liste.selected(); liste.auffrischen(l); if (d != 0) liste.set(l, sel); }
        String name = WlanName.jetzt(this);
        liste.ueberschrift = name != null ? name : getString(R.string.app_name);
        ansicht(LISTE);
    }

    Punkt.Item zeile(Seite.Teil t) {
        String s = !t.text.isEmpty() ? t.text : getString(Seite.WAHL.equals(t.art) ? R.string.select : R.string.empty_field);
        if (Seite.HAKEN.equals(t.art) || Seite.EINS.equals(t.art)) {
            Punkt.Item i = new Punkt.Item(s, null, t);
            i.haken = t.an ? 2 : 1;
            return i;
        }
        Punkt.Item i = new Punkt.Item(s, null, t);
        if (Seite.FELD.equals(t.art) && !t.wert.isEmpty()) i.rechts = t.wert.length() > 10 ? t.wert.substring(0, 10) : t.wert;
        if (Seite.WAHL.equals(t.art) && t.gewaehlt >= 0 && t.gewaehlt < t.optionen.size()) {
            String w = t.optionen.get(t.gewaehlt);
            i.rechts = w.length() > 10 ? w.substring(0, 10) : w;
        }
        return i;
    }

    /** Stelle in der Liste, zu der es nach Feld, Auswahl, Rueckfrage oder Text zurueckgeht. */
    void merken() { Punkt.Item i = liste.current(); platz = liste.selected(); platzText = i == null ? null : i.text; }

    void ansicht(int z) {
        zustand = z;
        boolean s = z == SEITE;
        liste.setVisibility(s || z == TEXT ? View.GONE : View.VISIBLE);
        rolle.setVisibility(z == TEXT ? View.VISIBLE : View.GONE);
        deckel.setVisibility(s ? View.GONE : View.VISIBLE);
        zeiger.setVisibility(s ? View.VISIBLE : View.GONE);
        feld.setVisibility(z == FELD ? View.VISIBLE : View.GONE);
        // Eine sichtbare Ansicht muss den Fokus haben, sonst haelt die Tastatur das letzte Feld fuer offen und behaelt die Punkt-Taste
        (z == FELD ? feld : s ? zeiger : z == TEXT ? rolle : liste).requestFocus();
    }

    void fragen(String frage, Runnable ja) {
        beiJa = ja;
        if (zustand == FELD) { feld.setText(""); feld.hideKeyboard(); }
        liste.status("");
        liste.fragen(frage, null, null);
        ansicht(FRAGE);
    }

    void waehle() {
        Punkt.Item it = liste.current();
        if (it == null) return;
        if (zustand == FRAGE) {
            boolean ja = liste.selected() == 1;
            Runnable r = beiJa; beiJa = null;
            if (ja && r != null) { r.run(); return; }
            nein();
            return;
        }
        if (zustand == AUSWAHL) {
            web.evaluateJavascript(Seite.waehlen(teil, liste.selected()), this::pruefeGetan);
            if (vonSeite) zurSeite(); else zurListe();
            return;
        }
        if ("neu".equals(it.tag)) { beginnen(); return; }
        if ("ende".equals(it.tag)) { finish(); return; }
        merken();
        if ("text".equals(it.tag)) { lesen.setText(seite.text); rolle.scrollTo(0, 0); ansicht(TEXT); return; }
        if ("seite".equals(it.tag)) { marke = null; vonSeite = false; ansicht(SEITE); return; }
        if (!(it.tag instanceof Seite.Teil)) return;
        final Seite.Teil t = (Seite.Teil) it.tag;
        if (t.gesperrt) { liste.status(getString(R.string.not_yet)); return; }
        switch (t.art) {
            case Seite.FELD: feldAuf(t); return;
            case Seite.WAHL: auswahlAuf(t); return;
            default:
                vonSeite = false;
                if (fragtBedingungen(t.art, t.text)) fragen(getString(R.string.accept_terms), () -> { bestaetigt.add(t.text); druecke(t); });
                else druecke(t);
        }
    }

    void auswahlAuf(Seite.Teil t) {
        if (t.optionen.isEmpty()) return;
        teil = t;
        vonSeite = zustand == SEITE;
        List<Punkt.Item> l = new ArrayList<>();
        for (int i = 0; i < t.optionen.size(); i++) { Punkt.Item o = new Punkt.Item(t.optionen.get(i)); o.haken = i == t.gewaehlt ? 2 : 1; l.add(o); }
        liste.set(l, Math.max(0, t.gewaehlt));
        liste.ueberschrift = t.text.isEmpty() ? getString(R.string.select) : t.text;
        ansicht(AUSWAHL);
    }

    /** Das gemeinte Element gibt es nicht mehr: nichts ist geschehen, und das muss man wissen. */
    void pruefeGetan(String antwort) { if (Seite.fehlt(antwort) && !isDestroyed()) Punkt.toast(this, getString(R.string.changed)); }

    /**
     * Nimmt man damit Nutzungsbedingungen an, ohne vorher selbst einen Haken gesetzt zu haben? art null = steht nicht in der Liste
     * (freier Zeiger), Aufschrift null = Inhalt einer fremden Adresse, die niemand lesen kann.
     */
    boolean fragtBedingungen(String art, String aufschrift) {
        if (Seite.HAKEN.equals(art) || Seite.EINS.equals(art) || seite == null || seite.dok.equals(hakenAuf)) return false;
        String t = aufschrift == null ? "" : aufschrift;
        if (bestaetigt.contains(t)) return false;
        boolean nimmtAn = ZUSTIMMEN.matcher(t).find() && !ABLEHNEN.matcher(t).find();
        if (!nimmtAn) {
            if (HARMLOS.matcher(t).find()) return false;
            // Links und Unbekanntes gibt es viele (Impressum, die AGB selbst): nur, was hineinfuehrt
            if (aufschrift != null && !Seite.KNOPF.equals(art) && !HINEIN.matcher(t).find()) return false;
        }
        boolean genannt = BEDINGUNGEN.matcher(seite.text).find();
        boolean zustimmen = nimmtAn || ZUSTIMMEN.matcher(seite.text).find();
        for (Seite.Teil x : seite.teile) {
            // Anmeldung mit Passwort, die Ordnung ist nur verlinkt: damit nimmt man nichts an
            if ("password".equals(x.typ) && !zustimmen) return false;
            if (BEDINGUNGEN.matcher(x.text).find()) genannt = true;
        }
        return genannt;
    }

    /** Den Haken bei den Bedingungen setzt der Nutzer selbst, das ist die Zustimmung. Ein von der Seite gesetzter zaehlt nicht. */
    void hakenMerken(Seite.Teil t) { if (Seite.HAKEN.equals(t.art) && BEDINGUNGEN.matcher(t.text).find()) hakenAuf = t.an ? null : t.dok; }

    void druecke(Seite.Teil t) {
        final String von = Seite.LINK.equals(t.art) ? web.getUrl() : null;
        hakenMerken(t);
        web.evaluateJavascript(Seite.druecken(t), a -> {
            if (isDestroyed() || offen) return;
            if (!Seite.fehlt(a)) { if (von != null) weg.push(von); return; }
            if (Seite.HAKEN.equals(t.art)) hakenAuf = null;
            pruefeGetan(a);
            if (zustand == STILL) zurListe();
        });
        eilig();
        if (Seite.HAKEN.equals(t.art) || Seite.EINS.equals(t.art)) { h.postDelayed(this::schauen, 80); return; }
        // Knopf oder Link: der Puls zeigt, dass etwas geschieht; aendert sich nichts, steht nach 5 s wieder die Liste da
        final Seite vorher = seite;
        warten(R.string.checking);
        h.postDelayed(() -> { if (zustand == STILL && !offen && seite == vorher && seite != null) pruefen(() -> { if (zustand == STILL && seite == vorher) zurListe(); }); }, 5000);
    }

    void zurListe() {
        if (seite == null) { warten(R.string.wait); return; }
        feld.hideKeyboard();
        zeichnen(false);
        h.postDelayed(this::schauen, 80);
    }

    void nein() {
        if (ssl != null) {   // eine Ebene zurueck: auf die Seite davor, oder gab es keine, zur Wahl „Noch einmal“ und „Beenden“
            SslErrorHandler x = ssl; ssl = null; x.cancel();
            web.stopLoading(); laedt = false;
            if (seite == null) { stoerung(getString(R.string.not_there)); return; }
            if (!weg.isEmpty() && weg.peek().equals(web.getUrl())) weg.pop();
            zurListe(); return;
        }
        if (vonSeite) zurSeite(); else zurListe();
    }

    // ---------- Felder ----------

    void feldAuf(Seite.Teil t) {
        teil = t; feldTaste = 0;
        vonSeite = zustand == SEITE;
        boolean geheim = "password".equals(t.typ);
        int art = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        if (geheim) art |= InputType.TYPE_TEXT_VARIATION_PASSWORD;
        else if ("email".equals(t.typ)) art |= InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        else if ("tel".equals(t.typ)) art = InputType.TYPE_CLASS_PHONE;
        else if ("number".equals(t.typ)) art = InputType.TYPE_CLASS_NUMBER;
        else art |= InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;   // die Tastatur soll Zugangsnamen weder vorschlagen noch lernen
        feld.setInputType(art);
        feld.setTypeface(Punkt.FONT);
        feld.setText(geheim ? "" : t.wert);
        feld.setSelection(feld.length());
        List<Punkt.Item> l = new ArrayList<>();
        Punkt.Item i = new Punkt.Item("", null, "feld");
        i.feld = true;
        l.add(i);
        liste.set(l, 0);
        liste.ueberschrift = t.text.isEmpty() ? getString(R.string.empty_field) : t.text;
        feld.aufAuswahl(liste, 0);
        ansicht(FELD);
        feld.post(() -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(feld, 0));
    }

    void feldFertig() {
        if (zustand != FELD) return;
        feldZu = SystemClock.uptimeMillis(); gedrueckt = 0;
        web.evaluateJavascript(Seite.schreiben(teil, feld.getText().toString()), this::pruefeGetan);
        feld.setText("");
        if (vonSeite) { zurSeite(); return; }
        zurListe();
        if (liste.selected() + 1 < liste.size()) liste.move(1);
    }

    // ---------- Seite zeigen ----------

    /** Aus einem Feld zurueck auf die Seite, der Zeiger steht noch dort. */
    void zurSeite() { feld.hideKeyboard(); liste.set(new ArrayList<>(), 0); ansicht(SEITE); }

    /** Zum naechsten oder vorigen bedienbaren Teil; gibt es keins, rollt die Seite. */
    void springe(int d) {
        if (seite == null || seite.teile.isEmpty()) { web.scrollBy(0, d * 120); return; }
        int i = -1, letztes = seite.teile.size() - 1;
        if (marke != null) for (int n = 0; n <= letztes; n++) if (seite.teile.get(n).nr == marke.nr && seite.teile.get(n).dok.equals(marke.dok)) i = n;
        i = i < 0 ? (d > 0 ? 0 : letztes) : Math.max(0, Math.min(letztes, i + d));
        final Seite.Teil ziel = marke = seite.teile.get(i);
        web.evaluateJavascript(Seite.zeigen(ziel), x -> h.postDelayed(() -> web.evaluateJavascript(Seite.LESEN, a -> {
            Seite s = Seite.aus(a);
            if (s == null || zustand != SEITE || marke != ziel) return;
            seite = s;
            for (Seite.Teil t : s.teile) if (t.nr == ziel.nr && t.dok.equals(ziel.dok)) { marke = t; @SuppressWarnings("deprecation") float f = web.getScale(); zeiger.hin(t.x * f, t.y * f); }
        }), 120));
    }

    void schiebe(int dx, int dy) {
        marke = null;
        float ny = zeiger.y + dy * 20;
        if (ny > zeiger.getHeight() - 12) web.scrollBy(0, 60); else if (ny < 12 && web.getScrollY() > 0) web.scrollBy(0, -Math.min(60, web.getScrollY()));
        zeiger.hin(zeiger.x + dx * 20, ny);
    }

    /** Punkt unter „Seite zeigen“: erst lesen, was jetzt wirklich unter dem Zeiger liegt, dann wie in der Liste behandeln. */
    void tippe() {
        @SuppressWarnings("deprecation") final float f = web.getScale();
        final float x = zeiger.x, y = zeiger.y;
        web.evaluateJavascript(Seite.LESEN, b -> {
            final Seite s = Seite.aus(b);
            if (s == null || zustand != SEITE || offen) return;
            seite = s;
            web.evaluateJavascript(Seite.unter(x / f, y / f), a -> {
                if (zustand != SEITE || offen) return;
                Seite.Teil t = null;
                for (Seite.Teil z : s.teile) if (String.valueOf(z.nr).equals(a)) t = z;
                if (t != null && Seite.FELD.equals(t.art)) { feldAuf(t); return; }
                if (t != null && Seite.WAHL.equals(t.art)) { auswahlAuf(t); return; }
                final String text = t != null ? t.text : Seite.zeichenkette(a);
                if (!fragtBedingungen(t == null ? null : t.art, text)) { if (t != null) hakenMerken(t); beruehre(x, y); return; }
                vonSeite = true;
                fragen(getString(R.string.accept_terms), () -> {
                    bestaetigt.add(text == null ? "" : text);
                    zurSeite();
                    // Inzwischen kann sich die Seite verschoben haben: nur tippen, wenn noch dasselbe dort liegt
                    web.evaluateJavascript(Seite.unter(x / f, y / f), c -> { if (a.equals(c)) beruehre(x, y); else Punkt.toast(this, getString(R.string.changed)); });
                });
            });
        });
    }

    void beruehre(float x, float y) {
        long t = SystemClock.uptimeMillis();
        MotionEvent a = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0), b = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0);
        web.dispatchTouchEvent(a); web.dispatchTouchEvent(b);
        a.recycle(); b.recycle();
        eilig();
    }

    // ---------- Tasten ----------

    static boolean punkt(int c) { return c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_NUMPAD_ENTER; }

    /** Im Feld loescht gehaltenes Zurueck weiter. */
    @Override protected boolean zurueckGehalten() { return zustand == FELD && feld.length() > 0; }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (zuviel(e)) return true;
        int c = e.getKeyCode();
        if (zustand == FELD) {
            if (punkt(c) || c == KeyEvent.KEYCODE_DPAD_DOWN) {
                // erst beim Loslassen, und nur wenn auch das Druecken schon dem Feld galt (derselbe Druck hat es sonst gerade geoeffnet)
                if (e.getAction() == KeyEvent.ACTION_DOWN) feldTaste = c; else if (feldTaste == c) { feldTaste = 0; feldFertig(); }
                return true;
            }
            if (c == KeyEvent.KEYCODE_BACK && feld.length() > 0) {
                // Zurueck loescht wie in Punkts Feldern, ist es leer, geht es zur Liste
                if (e.getAction() == KeyEvent.ACTION_DOWN) feld.getText().delete(feld.length() - 1, feld.length());
                return true;
            }
            if (c != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e);
        }
        boolean unsere = punkt(c) || c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN || c == KeyEvent.KEYCODE_BACK
            || (zustand == SEITE && (c == KeyEvent.KEYCODE_2 || c == KeyEvent.KEYCODE_4 || c == KeyEvent.KEYCODE_6 || c == KeyEvent.KEYCODE_8
                || c == KeyEvent.KEYCODE_DPAD_LEFT || c == KeyEvent.KEYCODE_DPAD_RIGHT));
        if (!unsere) return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN) {
            // Die T9-Tastatur behaelt nach einem Feld das naechste Druecken fuer sich, nur das Loslassen kommt an
            // (am Emulator gemessen). Sonst muesste man die Taste zweimal druecken.
            if (rest && punkt(c)) { rest = false; return true; }
            boolean ohne = gedrueckt != c && zustand != FELD && SystemClock.uptimeMillis() - feldZu < 30000;
            gedrueckt = 0;
            if (ohne) { feldZu = 0; taste(c, 0); }
            return true;
        }
        gedrueckt = c; feldZu = 0;
        if (punkt(c)) rest = false;
        taste(c, e.getRepeatCount());
        return true;
    }

    /** Eine Taste ausserhalb der Felder; wiederholt = wievielte Wiederholung beim Halten. */
    void taste(int c, int wiederholt) {
        if (c == KeyEvent.KEYCODE_BACK) { zurueck(); return; }
        if (punkt(c)) {
            if (wiederholt == 0) punktTaste();
            return;
        }
        int d = c == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1;
        if (zustand == SEITE) {
            switch (c) {
                case KeyEvent.KEYCODE_2: schiebe(0, -1); break;
                case KeyEvent.KEYCODE_8: schiebe(0, 1); break;
                case KeyEvent.KEYCODE_4: case KeyEvent.KEYCODE_DPAD_LEFT: schiebe(-1, 0); break;
                case KeyEvent.KEYCODE_6: case KeyEvent.KEYCODE_DPAD_RIGHT: schiebe(1, 0); break;
                default: springe(d);
            }
        } else if (zustand == TEXT) rolle.smoothScrollBy(0, d * Math.max(40, rolle.getHeight() - 70));
        else if (zustand != STILL) liste.move(d);
    }

    void punktTaste() { if (zustand == SEITE) tippe(); else if (zustand == TEXT) zurListe(); else if (zustand != STILL) waehle(); }

    void zurueck() {
        switch (zustand) {
            case FRAGE: beiJa = null; nein(); return;
            case FELD: feldZu = SystemClock.uptimeMillis(); if (vonSeite) { zurSeite(); return; } zurListe(); return;
            case AUSWAHL: if (vonSeite) { zurSeite(); return; } zurListe(); return;
            case TEXT: case SEITE: zurListe(); return;
            case STILL: if (seite != null && !offen) zurListe(); else finish(); return;
            default:
                // Vom Impressum oder den AGB zurueck zur Anmeldung (die WebView selbst ueberspringt Seiten ohne echte Beruehrung)
                while (seite != null && !weg.isEmpty()) {
                    String u = weg.pop();
                    if (u.equals(web.getUrl())) continue;
                    warten(R.string.wait); seite = null; laedt = true; geladenSeit = SystemClock.uptimeMillis();
                    web.loadUrl(u);
                    return;
                }
                finish();
        }
    }

    // ---------- Leben ----------

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        sichtbar = true;
        // Inzwischen in einem anderen WLAN: von vorn
        if (netz != null && !offen && !netz.equals(Netzprobe.wlan(this))) beginnen();
        web.onResume();
        h.removeCallbacks(takt); h.post(takt);
    }

    @Override protected void onPause() { super.onPause(); sichtbar = false; h.removeCallbacks(takt); web.onPause(); }

    /** Nichts behalten: keine Cookies, keine Eingaben, und die WebView gibt ihren Speicher erst mit dem Prozess zurueck. */
    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();
        WebStorage.getInstance().deleteAllData();
        web.clearCache(true);
        ((FrameLayout) web.getParent()).removeView(web);
        web.destroy();
        Netzprobe.cm(this).bindProcessToNetwork(null);
        super.onDestroy();
        if (isFinishing()) new Handler().postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 400);
    }
}
