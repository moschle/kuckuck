package de.schlenstedt.mp02.anmeldung;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Liest aus der geladenen Seite, was man dort bedienen kann (Knoepfe, Haken, Felder, Auswahl, Links), und bedient es.
 * Das Skript bleibt bei ES5: die WebView des MP02 ist Chrome 61. Der Inhalt von Passwortfeldern wird nie gelesen, nur ob etwas drinsteht.
 */
final class Seite {
    static final String KNOPF = "k", LINK = "l", HAKEN = "h", EINS = "r", FELD = "f", WAHL = "w";

    static final class Teil {
        int nr; String art, text, wert, typ; boolean an, gesperrt; float x, y;
        List<String> optionen = new ArrayList<>(); int gewaehlt;
    }

    String text = "";
    final List<Teil> teile = new ArrayList<>();
    /** Fassung zum Vergleichen: gleich = nichts neu zu zeichnen (ohne die Lage der Teile). */
    String fassung = "";

    static final String LESEN = "(function(){"
        + "var K=window.__kuckuck=[],R=[],T=[];"
        + "function sauber(s){return String(s||'').replace(/\\s+/g,' ').replace(/^ | $/g,'').substring(0,160)}"
        + "function da(e){if(!e.getClientRects().length)return false;var s=getComputedStyle(e);return s.visibility!='hidden'&&s.display!='none'}"
        + "function deckt(e){for(;e&&e.nodeType==1;e=e.parentNode)if(+getComputedStyle(e).opacity<0.05)return false;return true}"
        + "function bild(e){var i=e.querySelector&&e.querySelector('img[alt],[aria-label],svg title');return i?(i.getAttribute('alt')||i.getAttribute('aria-label')||i.textContent):''}"
        + "function name(e){var t=e.getAttribute('aria-label'),b=e.getAttribute('aria-labelledby'),d=e.ownerDocument;"
        + "if(!t&&b){b=d.getElementById(b.split(' ')[0]);t=b&&b.innerText}return t}"
        + "function schild(e){var t='',l=e.labels;if(l&&l.length)t=l[0].innerText;if(!sauber(t))t=name(e);"
        + "if(!sauber(t)&&(e.type=='checkbox'||e.type=='radio')&&e.parentNode)t=e.parentNode.innerText;"
        + "return sauber(t)||sauber(e.placeholder)||sauber(e.title)||(String(e.name||'').length>3?sauber(e.name):'')}"
        + "function neu(e,art,t){var r=e.getBoundingClientRect(),o={n:K.length,a:art,t:t,x:r.left+r.width/2,y:r.top+r.height/2,"
        + "g:!!e.disabled||e.getAttribute('aria-disabled')=='true'};K.push(e);R.push(o);return o}"
        + "function gang(e,zeiger){"
        + "if(e.nodeType!=1)return;var g=e.tagName.toLowerCase(),rolle=e.getAttribute('role'),o,i;"
        + "if(g=='script'||g=='style'||g=='noscript'||g=='template')return;"
        + "if(g=='iframe'){try{if(da(e)&&e.contentDocument&&e.contentDocument.body)gang(e.contentDocument.body,false)}catch(x){}return}"
        + "if(g=='input'||g=='textarea'||g=='select'){var y=(e.type||'').toLowerCase();if(y=='hidden'||y=='file')return;"
        + "var l=e.labels&&e.labels[0],sicht=da(e)&&deckt(e);"
        + "if(y=='checkbox'||y=='radio'){if(!sicht&&!(l&&da(l))&&!(e.parentNode&&da(e.parentNode)))return;o=neu(e,y=='radio'?'r':'h',schild(e));o.an=!!e.checked;return}"
        + "if(!sicht)return;"
        + "if(y=='submit'||y=='button'||y=='image'||y=='reset'){neu(e,'k',sauber(e.value)||sauber(e.alt)||sauber(name(e))||'OK');return}"
        + "if(g=='select'){o=neu(e,'w',schild(e));o.o=[];for(i=0;i<e.options.length&&i<300;i++)o.o.push(sauber(e.options[i].text));o.s=e.selectedIndex;return}"
        + "o=neu(e,'f',schild(e));o.ty=y;o.w=y=='password'?(e.value?'\\u2022\\u2022\\u2022\\u2022':''):sauber(e.value);return}"
        + "if(!da(e)&&getComputedStyle(e).display!='contents'){if(getComputedStyle(e).display=='none')return;}"
        + "else{"
        + "if(rolle=='checkbox'||rolle=='switch'||rolle=='radio'){o=neu(e,rolle=='radio'?'r':'h',sauber(name(e))||sauber(e.innerText));o.an=e.getAttribute('aria-checked')=='true';return}"
        + "var s=getComputedStyle(e),z=s.cursor=='pointer',t=sauber(e.innerText)||sauber(name(e))||sauber(bild(e)),"
        + "link=g=='a'&&e.hasAttribute('href'),knopf=g=='button'||g=='summary'||rolle=='button'||e.hasAttribute('onclick');"
        + "if(g=='label'){}"
        + "else if((link||knopf)&&t&&!e.querySelector('input:not([type=hidden]),select,textarea')){if(s.visibility!='hidden')neu(e,knopf||rolle=='button'?'k':'l',t);return}"
        + "else if(z&&!zeiger&&t&&t.length<80&&!e.querySelector('a[href],button,input,select,textarea,label,[role=button],[onclick]')){neu(e,'k',t);return}"
        + "zeiger=z}"
        + "if(e.shadowRoot)for(i=0;i<e.shadowRoot.children.length;i++)gang(e.shadowRoot.children[i],zeiger);"
        + "for(i=0;i<e.children.length;i++)gang(e.children[i],zeiger)}"
        + "if(document.body)gang(document.body,false);"
        + "return JSON.stringify({t:document.body?String(document.body.innerText).substring(0,20000):'',e:R})})()";

    /** null, wenn die Seite (noch) nichts hergibt. */
    static Seite aus(String antwort) {
        try {
            Object roh = new JSONTokener(antwort).nextValue();   // evaluateJavascript verpackt die Zeichenkette noch einmal
            if (!(roh instanceof String)) return null;
            JSONObject o = new JSONObject((String) roh);
            Seite s = new Seite();
            s.text = o.optString("t").replaceAll("[ \\t\\u00a0]+", " ").replaceAll(" ?\\n[ \\n]*", "\n").trim();
            StringBuilder f = new StringBuilder(s.text);
            JSONArray a = o.getJSONArray("e");
            for (int i = 0; i < a.length() && i < 120; i++) {
                JSONObject j = a.getJSONObject(i);
                Teil t = new Teil();
                t.nr = j.getInt("n"); t.art = j.getString("a"); t.text = j.optString("t"); t.wert = j.optString("w"); t.typ = j.optString("ty");
                t.an = j.optBoolean("an"); t.gesperrt = j.optBoolean("g"); t.gewaehlt = j.optInt("s", -1);
                t.x = (float) j.optDouble("x", 0); t.y = (float) j.optDouble("y", 0);
                JSONArray w = j.optJSONArray("o");
                if (w != null) for (int n = 0; n < w.length(); n++) t.optionen.add(w.getString(n));
                s.teile.add(t);
                f.append('\n').append(t.art).append(t.text).append('|').append(t.wert).append('|').append(t.an).append(t.gesperrt).append(t.gewaehlt).append(t.optionen.size());
            }
            s.fassung = f.toString();
            return s;
        } catch (Exception e) { return null; }
    }

    static String druecken(int nr) { return "(function(){var e=(window.__kuckuck||[])[" + nr + "];if(e)e.click()})()"; }

    /** Setzt den Wert so, dass auch Seiten es merken, die ihre Felder selbst verwalten (React, Vue). */
    static String schreiben(int nr, String wert) {
        return "(function(){var e=(window.__kuckuck||[])[" + nr + "];if(!e)return;"
            + "var w=e.ownerDocument.defaultView,p=e.tagName=='TEXTAREA'?w.HTMLTextAreaElement:w.HTMLInputElement;"
            + "e.focus();Object.getOwnPropertyDescriptor(p.prototype,'value').set.call(e," + text(wert) + ");"
            + "e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));e.blur()})()";
    }

    static String waehlen(int nr, int option) {
        return "(function(){var e=(window.__kuckuck||[])[" + nr + "];if(!e)return;e.selectedIndex=" + option
            + ";e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}))})()";
    }

    static String zeigen(int nr) { return "(function(){var e=(window.__kuckuck||[])[" + nr + "];if(e)e.scrollIntoView({block:'center'})})()"; }

    /** Als JavaScript-Zeichenkette; U+2028/2029 beenden vor ES2019 (Chrome 66) die Zeile. */
    private static String text(String s) { return JSONObject.quote(s).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029"); }
}
