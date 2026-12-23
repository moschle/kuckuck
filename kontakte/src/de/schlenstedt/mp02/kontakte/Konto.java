package de.schlenstedt.mp02.kontakte;

import android.accounts.AbstractAccountAuthenticator;
import android.accounts.Account;
import android.accounts.AccountAuthenticatorResponse;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.IBinder;

/** Androids Kontaktspeicher braucht fuer abgeglichene Kontakte ein Konto. Anmelden laesst sich hier nichts: Der Zugang liegt im Kalender. */
public class Konto extends Service {
    @Override public IBinder onBind(Intent i) { return new Pruefer(this).getIBinder(); }

    private static final class Pruefer extends AbstractAccountAuthenticator {
        Pruefer(Context c) { super(c); }
        private static Bundle nein() { throw new UnsupportedOperationException(); }
        @Override public Bundle editProperties(AccountAuthenticatorResponse r, String t) { return nein(); }
        @Override public Bundle addAccount(AccountAuthenticatorResponse r, String t, String a, String[] f, Bundle o) { return nein(); }
        @Override public Bundle confirmCredentials(AccountAuthenticatorResponse r, Account a, Bundle o) { return nein(); }
        @Override public Bundle getAuthToken(AccountAuthenticatorResponse r, Account a, String t, Bundle o) { return nein(); }
        @Override public String getAuthTokenLabel(String t) { return null; }
        @Override public Bundle updateCredentials(AccountAuthenticatorResponse r, Account a, String t, Bundle o) { return nein(); }
        @Override public Bundle hasFeatures(AccountAuthenticatorResponse r, Account a, String[] f) { return nein(); }
    }
}
