package com.benim.kombinle;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import com.android.installreferrer.api.InstallReferrerClient;
import com.android.installreferrer.api.InstallReferrerStateListener;
import com.android.installreferrer.api.ReferrerDetails;

/**
 * Arkadaşını getir: davet linki Google Play'e "&referrer=davet=KOD" ile gider.
 * Uygulama ilk açılışta Play'in kurulum yönlendirmesinden (Install Referrer) bu kodu bir kez okur
 * ve saklar; sayfa kayıt olurken kodu sunucuya gönderir. Kodu doğrulayan ve ödülü veren sunucudur.
 */
final class Davet {
    private static final String DOSYA = "davet";

    static void oku(final Context c) {
        final SharedPreferences sp = c.getSharedPreferences(DOSYA, Context.MODE_PRIVATE);
        if (sp.getBoolean("okundu", false)) return;
        final InstallReferrerClient istemci;
        try { istemci = InstallReferrerClient.newBuilder(c.getApplicationContext()).build(); } catch (Throwable t) { return; }
        try {
            istemci.startConnection(new InstallReferrerStateListener() {
                @Override public void onInstallReferrerSetupFinished(int durum) {
                    try {
                        if (durum == InstallReferrerClient.InstallReferrerResponse.OK) {
                            ReferrerDetails d = istemci.getInstallReferrer();
                            String kod = ayikla(d == null ? null : d.getInstallReferrer());
                            SharedPreferences.Editor e = sp.edit().putBoolean("okundu", true);
                            if (kod != null) e.putString("kod", kod);
                            e.apply();
                        } else if (durum == InstallReferrerClient.InstallReferrerResponse.FEATURE_NOT_SUPPORTED) {
                            sp.edit().putBoolean("okundu", true).apply();   // Play Store yok: tekrar denemeye gerek yok
                        }
                    } catch (Throwable t) { /* bir sonraki açılışta yeniden denenir */ }
                    try { istemci.endConnection(); } catch (Throwable t) { }
                }
                @Override public void onInstallReferrerServiceDisconnected() { }
            });
        } catch (Throwable t) { }
    }

    /* "davet=abc123def456&utm_source=..." içinden 12 haneli kodu çıkarır */
    static String ayikla(String ham) {
        if (ham == null || ham.length() > 400) return null;
        try {
            String s = Uri.decode(ham);
            for (String p : s.split("&")) {
                int i = p.indexOf('=');
                if (i > 0 && "davet".equals(p.substring(0, i))) {
                    String k = p.substring(i + 1).trim().toLowerCase(java.util.Locale.ROOT);
                    if (k.matches("[a-f0-9]{12}")) return k;
                }
            }
        } catch (Throwable t) { }
        return null;
    }

    static String kod(Context c) {
        String k = c.getSharedPreferences(DOSYA, Context.MODE_PRIVATE).getString("kod", "");
        return k != null && k.matches("[a-f0-9]{12}") ? k : "";
    }
}
