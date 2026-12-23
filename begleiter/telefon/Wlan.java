import android.net.wifi.WifiConfiguration; import android.os.IBinder; import android.util.Base64; import java.io.*; import java.lang.reflect.*; import org.json.*;
/** Legt WLANs am Telefon an, laeuft als Shell (app_process), braucht keine App. Eingabe: eine Base64-Zeile mit [{"s":Name,"p":Passwort,"h":versteckt}].
 *  Gibt nur Zahlen aus, nie Namen oder Passwoerter. Mit dem Argument „neu“ ersetzt das Passwort das eines vorhandenen Netzes gleichen Namens, sonst bleibt es, wie es ist. */
public class Wlan {
    static Object dienst;
    static Object ruf(String name, Object... a) throws Exception {
        for (Method m : dienst.getClass().getMethods()) {
            if (!m.getName().equals(name)) continue;
            Class<?>[] t = m.getParameterTypes(); Object[] x = new Object[t.length]; int k = 0; boolean gut = true;
            for (int i = 0; i < t.length; i++) {
                if (k < a.length && (t[i].isInstance(a[k]) || t[i] == int.class && a[k] instanceof Integer || t[i] == boolean.class && a[k] instanceof Boolean)) x[i] = a[k++];
                else if (t[i] == String.class) x[i] = "com.android.shell";   // neuere Android-Fassungen wollen den Paketnamen
                else gut = false;
            }
            if (gut && k == a.length) return m.invoke(dienst, x);
        }
        throw new NoSuchMethodException(name);
    }
    static int nummer(String ssid) throws Exception {
        Object l = ruf("getConfiguredNetworks");
        if (l != null) for (Object c : (java.util.List<?>) l.getClass().getMethod("getList").invoke(l)) if (ssid.equals(((WifiConfiguration) c).SSID)) return ((WifiConfiguration) c).networkId;
        return -1;
    }
    static java.util.HashSet<String> namen() throws Exception {
        java.util.HashSet<String> s = new java.util.HashSet<>(); Object l = ruf("getConfiguredNetworks");
        if (l != null) for (Object c : (java.util.List<?>) l.getClass().getMethod("getList").invoke(l)) s.add(((WifiConfiguration) c).SSID);
        return s;
    }
    public static void main(String[] args) {
        try {
            IBinder b = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "wifi");
            dienst = Class.forName("android.net.wifi.IWifiManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
            String z = new BufferedReader(new InputStreamReader(System.in)).readLine();
            JSONArray l = new JSONArray(new String(Base64.decode(z, 0), "UTF-8")); java.util.HashSet<String> da = namen(); int neu = 0, schon = 0, fehl = 0;
            for (int i = 0; i < l.length(); i++) {
                JSONObject n = l.getJSONObject(i); String s = "\"" + n.getString("s") + "\"", p = n.getString("p");
                boolean ersetzen = da.contains(s); if (ersetzen && !(args.length > 0 && args[0].equals("neu"))) { schon++; continue; }
                try {
                    WifiConfiguration c = new WifiConfiguration(); c.SSID = s; c.hiddenSSID = n.optBoolean("h"); if (ersetzen) c.networkId = nummer(s);
                    c.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK);
                    c.preSharedKey = p.matches("[0-9A-Fa-f]{64}") ? p : "\"" + p + "\"";
                    int id = (Integer) ruf("addOrUpdateNetwork", c);
                    if (id < 0 || !(Boolean) ruf("enableNetwork", id, false)) { fehl++; continue; }
                    neu++;
                } catch (Exception e) { fehl++; }
            }
            try { ruf("saveConfiguration"); } catch (NoSuchMethodException e) { }   // neuere Fassungen speichern selbst
            int drin = 0; da = namen(); for (int i = 0; i < l.length(); i++) if (da.contains("\"" + l.getJSONObject(i).getString("s") + "\"")) drin++;
            System.out.println("neu " + neu + ", schon da " + schon + ", nicht angenommen " + fehl + ", jetzt gespeichert " + drin + " von " + l.length());
            System.exit(drin == l.length() && fehl == 0 ? 0 : 1);
        } catch (Throwable e) { System.out.println("FEHLER " + e.getClass().getSimpleName()); System.exit(2); }
    }
}
