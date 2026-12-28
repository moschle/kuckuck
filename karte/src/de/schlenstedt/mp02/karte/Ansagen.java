package de.schlenstedt.mp02.karte;

import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import de.schlenstedt.mp02.ui.Zeichen;
import java.util.ArrayDeque;
import java.util.Locale;

/** Sprachausgabe fuer einen laufenden Weg. Ohne installierte Offline-TTS-Stimme kommen die Ansagen aus lokalen MP3-Dateien. */
final class Ansagen {
    enum Stimme {
        AUTO("auto", null, null, 0),
        HEART("heart", "Heart", "en", R.string.voice_english_us),
        WREN("wren", "Wren", "wren", R.string.voice_english_us),
        EVERLY("everly", "Everly", "everly", R.string.voice_english_us),
        HADLEY("hadley", "Hadley", "hadley", R.string.voice_english_us),
        BRYONY("bryony", "Bryony", "bryony", R.string.voice_english_uk),
        MAEVE("maeve", "Maeve", "maeve", R.string.voice_english_uk),
        MILES("miles", "Miles", "miles", R.string.voice_english_us),
        TREVOR("trevor", "Trevor", "trevor", R.string.voice_english_us),
        EDWIN("edwin", "Edwin", "edwin", R.string.voice_english_uk),
        HUGH("hugh", "Hugh", "hugh", R.string.voice_english_uk),
        THORSTEN("thorsten", "Thorsten", "de", R.string.voice_german);

        final String id, name, ordner;
        final int sprache;
        Stimme(String id, String name, String ordner, int sprache) {
            this.id = id; this.name = name; this.ordner = ordner; this.sprache = sprache;
        }
        String name(Context c) { return this == AUTO ? c.getString(R.string.voice_automatic) : name; }
        static Stimme aus(String id) {
            for (Stimme s : values()) if (s.id.equals(id)) return s;
            return AUTO;
        }
    }

    private final Context context;
    private final AudioManager audio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioAttributes attributes = new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) main.post(this::stop);
    };
    private final ArrayDeque<String> clips = new ArrayDeque<>();
    private TextToSpeech tts;
    private boolean ttsReady, aktiv, an, focus;
    private MediaPlayer player;
    private int generation, schritt = -1;
    private boolean frueh, nah, angekommen;
    private long zuletzt;
    private Stimme stimme;

    Ansagen(Context context, boolean an, String stimmenId) {
        this.context = context.getApplicationContext();
        this.an = an;
        stimme = Stimme.aus(stimmenId);
        audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    }

    boolean an() { return an; }
    Stimme stimme() { return stimme; }

    void stimmeWaehlen(Stimme neu) {
        reset();
        stimme = neu;
        if (aktiv && an) ttsStarten();
        probe();
    }

    void umschalten() {
        an = !an;
        reset();
        if (an && aktiv) {
            ttsStarten();
            sprich(context.getString(R.string.voice_enabled), "enabled");
        }
    }

    void resume() { aktiv = true; if (an) ttsStarten(); }
    void pause() { aktiv = false; reset(); }
    void close() { pause(); if (tts != null) { tts.shutdown(); tts = null; } }

    void probe() {
        if (!aktiv) return;
        boolean vorher = an;
        an = true;
        sprich(context.getString(R.string.voice_right), "right");
        an = vorher;
    }

    private void ttsStarten() {
        if (stimme != Stimme.AUTO || tts != null || context.getPackageManager().queryIntentServices(new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0).isEmpty()) return;
        tts = new TextToSpeech(context, status -> main.post(() -> {
            if (tts == null || status != TextToSpeech.SUCCESS || tts.getVoices() == null) return;
            Locale locale = Locale.getDefault();
            Voice stimme = null;
            for (Voice v : tts.getVoices()) {
                if (v.isNetworkConnectionRequired() || !v.getLocale().getLanguage().equals(locale.getLanguage())) continue;
                if (stimme == null || v.getLocale().equals(locale)) stimme = v;
            }
            if (stimme == null || tts.setVoice(stimme) != TextToSpeech.SUCCESS) return;
            tts.setAudioAttributes(attributes);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { main.post(() -> { if (aktuell(id)) { clips.clear(); focusFrei(); } }); }
                @Override public void onError(String id) { main.post(() -> { if (aktuell(id)) naechste(); }); }
            });
            ttsReady = true;
        }));
    }

    void reset() { stop(); schritt = -1; frueh = nah = angekommen = false; zuletzt = 0; }

    /** Einmal vorab, einmal unmittelbar vor der Abbiegung; am Ziel nur bei tatsaechlicher Ankunft. */
    void standort(int nr, int art, String strasse, double meter, float tempo) {
        if (!an || !aktiv || meter < 0) return;
        if (nr != schritt) {
            schritt = nr;
            frueh = nah = angekommen = false;
        }
        if (art == Zeichen.ZIEL && meter <= 25) {
            if (!angekommen) { angekommen = true; sprich(context.getString(R.string.voice_arrived), "arrived"); }
            return;
        }
        double schwelle = Math.max(40, Math.min(150, tempo * 5));
        if (!nah && meter <= schwelle) {
            nah = true;
            if (!frueh || SystemClock.elapsedRealtime() - zuletzt >= 5000) sag(art, strasse, meter < 30 ? 0 : meter);
            frueh = true;
        } else if (!frueh && meter <= 2000) {
            frueh = true;
            sag(art, strasse, meter);
        }
    }

    void neuBerechnen() { if (an && aktiv) sprich(context.getString(R.string.voice_recalculating), "recalculating"); }

    private void sag(int art, String strasse, double meter) {
        String clip = richtung(art);
        String text = context.getString(richtungText(art));
        if (strasse != null && !strasse.isEmpty() && art != Zeichen.ZIEL && art != Zeichen.KREISEL) {
            text = context.getString(R.string.voice_on_street, text, strasse);
        }
        zuletzt = SystemClock.elapsedRealtime();
        if (meter <= 0) { sprich(text, clip); return; }
        int[] weiten = {50, 100, 200, 300, 500, 1000, 2000};
        int naechste = weiten[0];
        for (int w : weiten) if (Math.abs(meter - w) < Math.abs(meter - naechste)) naechste = w;
        String entfernung = meter >= 1000
            ? context.getString(R.string.voice_in_km, String.format(Locale.getDefault(), "%.1f", meter / 1000))
            : context.getString(R.string.voice_in_m, Math.max(10, Math.round(meter / 10) * 10));
        sprich(entfernung + " " + text, "d" + naechste, clip);
    }

    private static String richtung(int art) {
        switch (art) {
            case Zeichen.LINKS: return "left";
            case Zeichen.RECHTS: return "right";
            case Zeichen.HALBLINKS: return "slight_left";
            case Zeichen.HALBRECHTS: return "slight_right";
            case Zeichen.SCHARF_LINKS: return "sharp_left";
            case Zeichen.SCHARF_RECHTS: return "sharp_right";
            case Zeichen.UMKEHREN: return "uturn";
            case Zeichen.KREISEL: return "roundabout";
            case Zeichen.ZIEL: return "destination";
            default: return "straight";
        }
    }

    private static int richtungText(int art) {
        switch (art) {
            case Zeichen.LINKS: return R.string.voice_left;
            case Zeichen.RECHTS: return R.string.voice_right;
            case Zeichen.HALBLINKS: return R.string.voice_slight_left;
            case Zeichen.HALBRECHTS: return R.string.voice_slight_right;
            case Zeichen.SCHARF_LINKS: return R.string.voice_sharp_left;
            case Zeichen.SCHARF_RECHTS: return R.string.voice_sharp_right;
            case Zeichen.UMKEHREN: return R.string.voice_uturn;
            case Zeichen.KREISEL: return R.string.voice_roundabout;
            case Zeichen.ZIEL: return R.string.voice_destination;
            default: return R.string.voice_straight;
        }
    }

    private void sprich(String text, String... dateien) {
        if (!an || !aktiv) return;
        stop();
        if (audio != null && audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC,
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        focus = audio != null;
        for (String datei : dateien) clips.add(datei);
        if (stimme == Stimme.AUTO && ttsReady && tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "route-" + generation) == TextToSpeech.SUCCESS) return;
        naechste();
    }

    private boolean aktuell(String id) { return ("route-" + generation).equals(id); }

    private void naechste() {
        if (clips.isEmpty()) { focusFrei(); return; }
        int nr = generation;
        String ordner = stimme == Stimme.AUTO ? ("de".equals(Locale.getDefault().getLanguage()) ? "de" : "en") : stimme.ordner;
        try (AssetFileDescriptor f = context.getAssets().openFd("ansagen/" + ordner + "/" + clips.remove() + ".mp3")) {
            MediaPlayer p = new MediaPlayer();
            player = p;
            p.setAudioAttributes(attributes);
            p.setDataSource(f.getFileDescriptor(), f.getStartOffset(), f.getLength());
            p.setOnPreparedListener(m -> { if (nr == generation && player == m) m.start(); });
            p.setOnCompletionListener(m -> { if (nr == generation && player == m) { m.release(); player = null; naechste(); } });
            p.setOnErrorListener((m, what, extra) -> { if (nr == generation && player == m) stop(); return true; });
            p.prepareAsync();
        } catch (Exception e) { stop(); }
    }

    private void focusFrei() {
        if (focus) audio.abandonAudioFocus(focusListener);
        focus = false;
    }

    private void stop() {
        generation++;
        clips.clear();
        if (tts != null) tts.stop();
        if (player != null) { player.release(); player = null; }
        focusFrei();
    }
}
