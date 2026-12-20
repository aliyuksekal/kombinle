package com.benim.kombinle;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.provider.Settings;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.webkit.WebViewAssetLoader;

import org.json.JSONObject;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Kombinle ana ekranı: sayfa uygulamanın içinden (assets/www) güvenli bir https
 * adresiyle açılır. Uygulama dışındaki adreslere WebView içinde gidilmez.
 */
public class AnaEkran extends Activity {

    static final String KOK = "https://appassets.androidplatform.net";
    static final String SAYFA = KOK + "/assets/www/index.html";

    private static final int ISTEK_DOSYA = 11, ISTEK_SES = 12, ISTEK_KAYDET = 13, ISTEK_KAMERA = 14;
    private static final int IZIN_KONUM = 21, IZIN_KAMERA = 22, IZIN_KONUM_YEREL = 23, IZIN_BILDIRIM = 24;
    /* bildirime dokunarak açıldıysa sayfanın açacağı yer (bildirim / mesaj) */
    volatile String acilacak = "";
    private String konumIstek;

    WebView web;
    private FrameLayout kok;
    private Kopru kopru;
    Reklamci reklamci;
    private WebViewAssetLoader yukleyici;
    private ValueCallback<Uri[]> dosyaGeriDonus;
    private GeolocationPermissions.Callback konumGeriDonus;
    private String konumKaynak;
    private PermissionRequest bekleyenIzin;
    private String sesIstek, kaydetIstek, kameraIstek;
    private byte[] kaydetVeri;
    private long sonGeri = 0;
    private boolean koyuCubuk;
    final Handler ui = new Handler(Looper.getMainLooper());

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        geriKaydet();
        Davet.oku(this);   // arkadaşını getir: Play'den davet kodu (yalnız ilk açılışta)
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        koyuCubuk = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        kok = new FrameLayout(this);
        kok.setBackgroundColor(ACILIS_RENGI);   // açılış animasyonuyla aynı mor: beyaz parlama olmaz
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        // uygulama gibi dursun: sayfanın kenarında kaydırma çizgisi görünmez
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        kok.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(kok);
        cubuklariAyarla(true);
        zeminRengi(ACILIS_RENGI);

        // Sistem çubukları ve klavye kadar boşluk bırak (Android 15 kenardan kenara ekran)
        ViewCompat.setOnApplyWindowInsetsListener(kok, (v, ic) -> {
            Insets s = ic.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets k = ic.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(s.left, s.top, s.right, Math.max(s.bottom, k.bottom));
            return WindowInsetsCompat.CONSUMED;
        });

        boolean hataAyikla = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        WebView.setWebContentsDebuggingEnabled(hataAyikla);

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setGeolocationEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setJavaScriptCanOpenWindowsAutomatically(false);
        ws.setSupportMultipleWindows(false);
        ws.setSupportZoom(false);
        ws.setBuiltInZoomControls(false);
        ws.setTextZoom(100);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 26) ws.setSafeBrowsingEnabled(true);
        // MET Norway hava servisi uygulamanın kendini tanıtmasını ister
        ws.setUserAgentString(ws.getUserAgentString() + " Kombinle/" + surum() + " (Android; matali.truz@gmail.com)");

        yukleyici = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        kopru = new Kopru(this);
        web.addJavascriptInterface(kopru, "KombinleNative");
        try {
            reklamci = new Reklamci(this, kopru, kok);
        } catch (Throwable t) {
            reklamci = null;
        }

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return yukleyici.shouldInterceptRequest(r.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (KOK.equals(u.getScheme() + "://" + u.getHost())) return false;
                disariAc(u);
                return true;
            }

            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) {
                kopru.guvenli = url != null && url.startsWith(KOK + "/");
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (dosyaGeriDonus != null) dosyaGeriDonus.onReceiveValue(null);
                dosyaGeriDonus = cb;
                Intent i;
                String[] turler = p.getAcceptTypes();
                boolean resim = turler != null && turler.length > 0 && turler[0] != null && turler[0].startsWith("image");
                if (resim) {
                    i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.setType("image/*");
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    if (p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                } else {
                    i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
                }
                try {
                    startActivityForResult(i, ISTEK_DOSYA);
                } catch (ActivityNotFoundException e) {
                    dosyaGeriDonus = null;
                    cb.onReceiveValue(null);
                }
                return true;
            }

            @Override
            public void onPermissionRequest(PermissionRequest r) {
                ui.post(() -> webIzni(r));
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest r) {
                if (bekleyenIzin == r) bekleyenIzin = null;
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String kaynak, GeolocationPermissions.Callback cb) {
                if (!(KOK).equals(kaynak) && !(KOK + "/").equals(kaynak)) {
                    cb.invoke(kaynak, false, false);
                    return;
                }
                if (izinVar(Manifest.permission.ACCESS_COARSE_LOCATION) || izinVar(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    cb.invoke(kaynak, true, false);
                } else {
                    konumGeriDonus = cb;
                    konumKaynak = kaynak;
                    requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION}, IZIN_KONUM);
                }
            }
        });

        if (b != null) web.restoreState(b);
        if (web.getUrl() == null) web.loadUrl(SAYFA);
        acilacakAl(getIntent());
        BildirimIscisi.planla(this);
        Sabah.planla(this);
        ModelIndir.arkaPlanModeli(this);
    }

    private void acilacakAl(Intent i) {
        String a = i != null ? i.getStringExtra("ac") : null;
        acilacak = "mesaj".equals(a) || "bildirim".equals(a) || "sabah".equals(a) ? a : "";
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        acilacakAl(i);
        if (!acilacak.isEmpty() && web != null && kopru != null && kopru.guvenli) {
            final String ne = acilacak;
            acilacak = "";
            try { web.evaluateJavascript("window.dispatchEvent(new CustomEvent('kbac',{detail:{ne:'" + ne + "'}}))", null); } catch (Throwable ignored) { }
        }
    }

    /** Android 13+: bildirim izni bir kez sorulur; reddedilirse bir daha sorulmaz (ayarlardan açılabilir). */
    void bildirimIzniIste() {
        if (Build.VERSION.SDK_INT < 33 || BildirimIscisi.izinVar(this)) return;
        android.content.SharedPreferences a = getSharedPreferences("bildirim", MODE_PRIVATE);
        if (a.getBoolean("soruldu", false)) return;
        a.edit().putBoolean("soruldu", true).apply();
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, IZIN_BILDIRIM);
    }

    String surum() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0";
        }
    }

    private boolean izinVar(String p) {
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    private void webIzni(PermissionRequest r) {
        boolean kamera = false;
        for (String s : r.getResources()) if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(s)) kamera = true;
        if (!kamera || !KOK.equals(r.getOrigin().getScheme() + "://" + r.getOrigin().getHost())) {
            r.deny();
            return;
        }
        if (izinVar(Manifest.permission.CAMERA)) {
            r.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
        } else {
            bekleyenIzin = r;
            requestPermissions(new String[]{Manifest.permission.CAMERA}, IZIN_KAMERA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int kod, String[] izinler, int[] sonuc) {
        super.onRequestPermissionsResult(kod, izinler, sonuc);
        boolean verildi = false;
        for (int s : sonuc) if (s == PackageManager.PERMISSION_GRANTED) verildi = true;
        if (kod == IZIN_KONUM && konumGeriDonus != null) {
            konumGeriDonus.invoke(konumKaynak, verildi, false);
            konumGeriDonus = null;
        } else if (kod == IZIN_KONUM_YEREL && konumIstek != null) {
            String r = konumIstek;
            konumIstek = null;
            if (verildi) konumAl(r);
            else kopru.gonder(r, false, "hata", "izin");
        } else if (kod == IZIN_KAMERA && bekleyenIzin != null) {
            if (verildi) bekleyenIzin.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
            else bekleyenIzin.deny();
            bekleyenIzin = null;
        }
    }

    /* ---------------- konum (telefonun kendi konum servisi + ilçe adı) ---------------- */

    void konumBaslat(String istek) {
        if (izinVar(Manifest.permission.ACCESS_COARSE_LOCATION) || izinVar(Manifest.permission.ACCESS_FINE_LOCATION)) {
            konumAl(istek);
            return;
        }
        if (konumIstek != null) kopru.gonder(konumIstek, false, "hata", "iptal");
        konumIstek = istek;
        requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION}, IZIN_KONUM_YEREL);
    }

    @SuppressLint("MissingPermission")
    private void konumAl(final String istek) {
        final LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (lm == null) {
            kopru.gonder(istek, false, "hata", "yok");
            return;
        }
        boolean ag = false, gps = false;
        try { ag = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER); } catch (Exception ignored) { }
        try { gps = lm.isProviderEnabled(LocationManager.GPS_PROVIDER); } catch (Exception ignored) { }
        if (!ag && !gps) {
            kopru.gonder(istek, false, "hata", "kapali");
            return;
        }
        // Son bilinen konum yeterince yeniyse hemen kullan
        Location en = null;
        for (String p : new String[]{"fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (en == null || l.getTime() > en.getTime())) en = l;
            } catch (Exception ignored) { }
        }
        final Location eski = en;
        if (en != null && System.currentTimeMillis() - en.getTime() < 20 * 60 * 1000L) {
            konumBitir(istek, en);
            return;
        }
        final AtomicBoolean bitti = new AtomicBoolean(false);
        final String saglayici = ag ? LocationManager.NETWORK_PROVIDER : LocationManager.GPS_PROVIDER;
        ui.postDelayed(() -> {
            if (bitti.compareAndSet(false, true)) {
                if (eski != null) konumBitir(istek, eski);
                else kopru.gonder(istek, false, "hata", "zaman");
            }
        }, 15000);
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                lm.getCurrentLocation(saglayici, null, getMainExecutor(), l -> {
                    if (!bitti.compareAndSet(false, true)) return;
                    if (l != null) konumBitir(istek, l);
                    else if (eski != null) konumBitir(istek, eski);
                    else kopru.gonder(istek, false, "hata", "zaman");
                });
            } else {
                lm.requestSingleUpdate(saglayici, new android.location.LocationListener() {
                    @Override public void onLocationChanged(Location l) {
                        if (bitti.compareAndSet(false, true)) konumBitir(istek, l);
                    }
                    @Override public void onStatusChanged(String p, int s, Bundle b) { }
                    @Override public void onProviderEnabled(String p) { }
                    @Override public void onProviderDisabled(String p) { }
                }, Looper.getMainLooper());
            }
        } catch (Exception e) {
            if (bitti.compareAndSet(false, true)) {
                if (eski != null) konumBitir(istek, eski);
                else kopru.gonder(istek, false, "hata", "yok");
            }
        }
    }

    private void konumBitir(final String istek, final Location l) {
        final double lat = l.getLatitude(), lon = l.getLongitude();
        Executors.newSingleThreadExecutor().execute(() -> {
            String ad = "";
            try {
                if (Geocoder.isPresent()) {
                    @SuppressWarnings("deprecation")
                    List<Address> a = new Geocoder(this, Locale.getDefault()).getFromLocation(lat, lon, 1);
                    if (a != null && !a.isEmpty()) {
                        Address x = a.get(0);
                        String ilce = x.getSubAdminArea() != null ? x.getSubAdminArea() : x.getLocality();
                        if (ilce == null) ilce = x.getSubLocality();
                        String il = x.getAdminArea();
                        if (ilce != null && il != null && !ilce.equals(il)) ad = ilce + ", " + il;
                        else if (il != null) ad = il;
                        else if (ilce != null) ad = ilce;
                    }
                }
            } catch (Exception ignored) { }
            JSONObject o = new JSONObject();
            try {
                o.put("req", istek);
                o.put("ok", true);
                o.put("lat", lat);
                o.put("lon", lon);
                o.put("dogruluk", l.hasAccuracy() ? Math.round(l.getAccuracy()) : -1);
                o.put("ad", ad.length() > 60 ? ad.substring(0, 60) : ad);
            } catch (Exception ignored) { }
            kopru.gonder(o);
        });
    }

    void konumAyarlariAc() {
        try {
            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        } catch (Exception ignored) { }
    }

    /* ---------------- ses tanıma ---------------- */

    void sesBaslat(String istek, String dil) {
        if (sesIstek != null) kopru.gonder(sesIstek, false, "iptal", true);
        sesIstek = istek;
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, dil);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, dil);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.ses_soyle));
        try {
            startActivityForResult(i, ISTEK_SES);
        } catch (ActivityNotFoundException e) {
            sesIstek = null;
            Toast.makeText(this, R.string.ses_yok, Toast.LENGTH_SHORT).show();
            kopru.gonder(istek, false, "yok", true);
        }
    }

    /* ---------------- dosya kaydetme (yedek) ---------------- */

    void kaydetBaslat(String istek, String ad, String tur, byte[] veri) {
        if (kaydetIstek != null) kopru.gonder(kaydetIstek, false, "iptal", true);
        kaydetIstek = istek;
        kaydetVeri = veri;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(tur);
        i.putExtra(Intent.EXTRA_TITLE, ad);
        try {
            startActivityForResult(i, ISTEK_KAYDET);
        } catch (ActivityNotFoundException e) {
            kaydetIstek = null;
            kaydetVeri = null;
            kopru.gonder(istek, false, "yok", true);
        }
    }

    /* ---------------- Kombinle kamerası ---------------- */

    void kameraBaslat(String istek, String secenek) {
        if (kameraIstek != null) kopru.gonder(kameraIstek, false, "iptal", true);
        kameraIstek = istek;
        kameraKlasoruTemizle();
        Intent i = new Intent(this, KameraEkrani.class);
        i.putExtra(KameraEkrani.SECENEK, secenek);
        try {
            startActivityForResult(i, ISTEK_KAMERA);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        } catch (Exception e) {
            kameraIstek = null;
            kopru.gonder(istek, false, "hata", "kamera");
        }
    }

    void kameraKlasoruTemizle() {
        java.io.File[] l = new java.io.File(getCacheDir(), "kamera").listFiles();
        if (l == null) return;
        for (java.io.File f : l) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    @Override
    protected void onActivityResult(int kod, int sonuc, Intent veri) {
        super.onActivityResult(kod, sonuc, veri);
        if (kod == ISTEK_KAMERA) {
            String istek = kameraIstek;
            kameraIstek = null;
            if (istek == null) return;
            String[] d = veri == null ? null : veri.getStringArrayExtra(KameraEkrani.SONUC_DOSYALAR);
            if (sonuc == RESULT_OK && d != null && d.length > 0) {
                org.json.JSONArray a = new org.json.JSONArray();
                for (String x : d) a.put(x);
                kopru.gonder(istek, true, "dosyalar", a);
            } else if (sonuc == RESULT_OK && veri != null && veri.getBooleanExtra(KameraEkrani.SONUC_GALERI, false)) {
                kopru.gonder(istek, true, "galeri", true);
            } else {
                String h = veri == null ? null : veri.getStringExtra(KameraEkrani.SONUC_HATA);
                kopru.gonder(istek, false, h != null ? "hata" : "iptal", h != null ? h : (Object) true);
            }
            return;
        }
        if (kod == ISTEK_DOSYA) {
            if (dosyaGeriDonus == null) return;
            Uri[] secilen = null;
            if (sonuc == RESULT_OK && veri != null) {
                ArrayList<Uri> l = new ArrayList<>();
                ClipData c = veri.getClipData();
                if (c != null) for (int i = 0; i < c.getItemCount() && i < 30; i++) l.add(c.getItemAt(i).getUri());
                else if (veri.getData() != null) l.add(veri.getData());
                if (!l.isEmpty()) secilen = l.toArray(new Uri[0]);
            }
            dosyaGeriDonus.onReceiveValue(secilen);
            dosyaGeriDonus = null;
        } else if (kod == ISTEK_SES) {
            String istek = sesIstek;
            sesIstek = null;
            if (istek == null) return;
            String metin = null;
            if (sonuc == RESULT_OK && veri != null) {
                ArrayList<String> l = veri.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (l != null && !l.isEmpty()) metin = l.get(0);
            }
            if (metin != null) kopru.gonder(istek, true, "metin", metin);
            else kopru.gonder(istek, false, "iptal", true);
        } else if (kod == ISTEK_KAYDET) {
            final String istek = kaydetIstek;
            final byte[] b = kaydetVeri;
            kaydetIstek = null;
            kaydetVeri = null;
            if (istek == null) return;
            if (sonuc != RESULT_OK || veri == null || veri.getData() == null || b == null) {
                kopru.gonder(istek, false, "iptal", true);
                return;
            }
            final Uri u = veri.getData();
            new Thread(() -> {
                boolean ok = false;
                try (OutputStream o = getContentResolver().openOutputStream(u, "wt")) {
                    if (o != null) {
                        o.write(b);
                        ok = true;
                    }
                } catch (Exception ignored) {
                }
                kopru.gonder(istek, ok, "yazildi", ok);
            }).start();
        }
    }

    /* ---------------- görünüm ---------------- */

    static final int ACILIS_RENGI = 0xFF0C0720;   // açılış animasyonunun zemin rengiyle birebir aynı

    /** Temanın zemin rengi (sayfa bildirir): kenar boşlukları ve kaydırma taşmasında görünür. */
    void zeminRengi(int renk) {
        kok.setBackgroundColor(renk);
        getWindow().getDecorView().setBackgroundColor(renk);
    }

    void cubuklariAyarla(boolean koyu) {
        koyuCubuk = koyu;
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.setAppearanceLightStatusBars(!koyu);
        c.setAppearanceLightNavigationBars(!koyu);
    }

    /** Metin paylaşımı: hedef "whatsapp" ise doğrudan WhatsApp (yüklü değilse paylaşım menüsü). */
    void metinPaylas(String metin, String hedef) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, metin);
        if ("whatsapp".equals(hedef)) {
            for (String p : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
                try {
                    startActivity(new Intent(i).setPackage(p));
                    return;
                } catch (ActivityNotFoundException ignored) {
                }
            }
        }
        try {
            startActivity(Intent.createChooser(i, getString(R.string.paylas_baslik)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.tarayici_yok, Toast.LENGTH_SHORT).show();
        }
    }

    /** Play'in uygulama içi puanlama penceresi. Google kotası nedeniyle her istekte görünmeyebilir. */
    void puanIste(String istek) {
        try {
            final com.google.android.play.core.review.ReviewManager m = com.google.android.play.core.review.ReviewManagerFactory.create(this);
            m.requestReviewFlow().addOnCompleteListener(g -> {
                if (!g.isSuccessful()) {
                    kopru.gonder(istek, false, "hata", "akis");
                    return;
                }
                m.launchReviewFlow(this, g.getResult()).addOnCompleteListener(s -> kopru.gonder(istek, true, "bitti", true));
            });
        } catch (Throwable t) {
            kopru.gonder(istek, false, "hata", "yok");
        }
    }

    /** Ana ekrana widget ekleme penceresi (Android 8+, başlatıcı destekliyorsa). */
    boolean widgetEkle() {
        try {
            android.appwidget.AppWidgetManager m = getSystemService(android.appwidget.AppWidgetManager.class);
            if (m == null || Build.VERSION.SDK_INT < 26 || !m.isRequestPinAppWidgetSupported()) return false;
            return m.requestPinAppWidget(new android.content.ComponentName(this, Sabah.Widget.class), null, null);
        } catch (Throwable t) {
            return false;
        }
    }

    void disariAc(Uri u) {
        String s = u.getScheme();
        if (!"https".equals(s) && !"mailto".equals(s)) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.tarayici_yok, Toast.LENGTH_SHORT).show();
        }
    }

    // Android 16 (API 36) hedeflenince onBackPressed çağrılmaz; 13+ cihazlarda geri tuşu bu geri çağırmayla gelir
    private Object geriCagri;

    private void geriKaydet() {
        if (Build.VERSION.SDK_INT < 33 || geriCagri != null) return;
        android.window.OnBackInvokedCallback c = this::geriIsle;
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, c);
        geriCagri = c;
    }

    private void uygulamadanCik() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (isTaskRoot()) moveTaskToBack(true); else finish();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        geriIsle();
    }

    private void geriIsle() {
        if (web != null && web.canGoBack()) {
            web.goBack();
            return;
        }
        long simdi = System.currentTimeMillis();
        // sayfa "çıkmak istiyor musun?" sorusunu kendisi sorar; sayfa yanıt vermiyorsa iki basışta çıkılır
        if (kopru == null || !kopru.guvenli || (simdi - sonGeri < 2000 && kopru.sonGeriYanit < sonGeri)) {
            if (kopru == null || !kopru.guvenli) {
                if (simdi - sonGeri >= 2000) { sonGeri = simdi; Toast.makeText(this, R.string.cikis, Toast.LENGTH_SHORT).show(); return; }
            }
            uygulamadanCik();
            return;
        }
        sonGeri = simdi;
        try { web.evaluateJavascript("window.dispatchEvent(new CustomEvent('kbgeri'))", null); } catch (Throwable ignored) { }
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        if (web != null) web.saveState(b);
    }

    @Override
    protected void onPause() {
        super.onPause();
        BildirimIscisi.onPlanda = false;
        BildirimIscisi.yakindaBak(this);
        if (web != null) web.onPause();
        if (reklamci != null) reklamci.duraklat();
    }

    @Override
    protected void onResume() {
        super.onResume();
        BildirimIscisi.onPlanda = true;
        BildirimIscisi.temizle(this);
        if (web != null) web.onResume();
        if (reklamci != null) reklamci.devam();
    }

    @Override
    protected void onDestroy() {
        if (kopru != null) kopru.kapat();
        if (reklamci != null) reklamci.kapat();
        if (web != null) {
            ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    static String json(Object o) {
        return JSONObject.quote(String.valueOf(o));
    }
}
