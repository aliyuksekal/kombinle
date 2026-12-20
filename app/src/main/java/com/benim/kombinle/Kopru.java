package com.benim.kombinle;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.speech.tts.TextToSpeech;
import android.webkit.JavascriptInterface;

import java.util.Locale;

import com.google.mlkit.common.MlKitException;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions;

import java.io.ByteArrayOutputStream;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Sayfa ile telefon arasındaki köprü (window.KombinleNative).
 * Yalnızca uygulamanın kendi sayfası (appassets) açıkken çalışır; yanıtlar
 * sayfaya 'kbyerel' olayıyla döner: detail = {req, ok, ...}
 */
public final class Kopru {

    private static final int EN_FAZLA_RESIM = 4 * 1024 * 1024;   // etiketleme için base64 sınırı
    private static final int EN_FAZLA_DOSYA = 150 * 1024 * 1024; // yedek dosyası sınırı

    /* aynı anda en fazla 4 ağ isteği: sayfa ne kadar çağırırsa çağırsın telefon yorulmaz */
    private static final java.util.concurrent.ExecutorService AG = java.util.concurrent.Executors.newFixedThreadPool(4);
    /* Kombinle modeli tek sırada çalışır: aynı anda birden çok fotoğraf belleği şişirmez */
    private static final java.util.concurrent.ExecutorService MODEL_SIRA = java.util.concurrent.Executors.newSingleThreadExecutor();

    private final AnaEkran ekran;
    private final Odeme odeme;
    private ImageLabeler etiketleyici;
    private SubjectSegmenter ayirici;
    private KombinleModeli model;
    private KombinleParca parca;
    volatile boolean guvenli = false;
    volatile long sonGeriYanit = 0;

    Kopru(AnaEkran ekran) {
        this.ekran = ekran;
        this.odeme = new Odeme(ekran, this);
        this.odeme.baslat();
    }

    private static boolean istekGecerli(String r) {
        return r != null && r.length() <= 24 && r.matches("[a-z0-9]+");
    }

    /* ---------------- genel ---------------- */

    @JavascriptInterface
    public String surum() {
        return guvenli ? ekran.surum() : "";
    }

    /* arkadaşını getir: Play kurulum yönlendirmesinden gelen davet kodu (yoksa boş) */
    @JavascriptInterface
    public String davetKodu() {
        return guvenli ? Davet.kod(ekran) : "";
    }

    @JavascriptInterface
    public void cubuk(final boolean koyu) {
        if (!guvenli) return;
        ekran.ui.post(() -> ekran.cubuklariAyarla(koyu));
    }

    /** Sayfa geri tuşunu karşıladı. */
    @JavascriptInterface
    public void geriAlindi() {
        if (guvenli) sonGeriYanit = System.currentTimeMillis();
    }

    /** Sayfadaki "Evet, çık" onayı. */
    @JavascriptInterface
    public void cik() {
        if (!guvenli) return;
        ekran.ui.post(ekran::finish);
    }

    @JavascriptInterface
    public void zemin(final String hex) {
        if (!guvenli || hex == null || !hex.matches("#[0-9a-fA-F]{6}")) return;
        final int renk = 0xFF000000 | Integer.parseInt(hex.substring(1), 16);
        ekran.ui.post(() -> ekran.zeminRengi(renk));
    }

    /* ---------------- sesli yanıt (telefonun metin okuma motoru) ---------------- */

    private TextToSpeech okuyucu;
    private volatile boolean okuyucuHazir = false;
    private String bekleyenMetin, bekleyenDil;

    @JavascriptInterface
    public void konus(final String metin, final String dil) {
        if (!guvenli || metin == null) return;
        final String m = metin.length() > 1200 ? metin.substring(0, 1200) : metin;
        final String d = dil != null && dil.matches("[a-zA-Z]{2}(-[a-zA-Z]{2})?") ? dil : "tr-TR";
        ekran.ui.post(() -> {
            try {
                if (okuyucu == null) {
                    bekleyenMetin = m; bekleyenDil = d;
                    okuyucu = new TextToSpeech(ekran.getApplicationContext(), durum -> {
                        okuyucuHazir = durum == TextToSpeech.SUCCESS;
                        if (okuyucuHazir && bekleyenMetin != null) { oku(bekleyenMetin, bekleyenDil); bekleyenMetin = null; }
                    });
                } else if (okuyucuHazir) {
                    oku(m, d);
                } else {
                    bekleyenMetin = m; bekleyenDil = d;
                }
            } catch (Throwable ignored) {
            }
        });
    }

    private String secilenDil;

    private void oku(String m, String d) {
        try {
            if (!d.equals(secilenDil)) {
                Locale yer = Locale.forLanguageTag(d);
                okuyucu.setLanguage(yer);
                enIyiSes(yer);
                secilenDil = d;
            }
            // doğal tını: perde ve hız oynatılmaz, çok az yavaş okunur
            okuyucu.setPitch(1.0f);
            okuyucu.setSpeechRate(0.95f);
            okuyucu.speak(m, TextToSpeech.QUEUE_FLUSH, null, "kombinle");
        } catch (Throwable ignored) {
        }
    }

    /* Telefonda bu dil için kurulu en kaliteli sesi seçer (internet istemeyen sesler öncelikli) */
    private void enIyiSes(Locale yer) {
        try {
            java.util.Set<android.speech.tts.Voice> sesler = okuyucu.getVoices();
            if (sesler == null) return;
            android.speech.tts.Voice simdiki = okuyucu.getVoice(), en = null;
            int enPuan = Integer.MIN_VALUE;
            for (android.speech.tts.Voice v : sesler) {
                Locale l = v.getLocale();
                if (l == null || !l.getLanguage().equals(yer.getLanguage())) continue;
                java.util.Set<String> o = v.getFeatures();
                if (o != null && o.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                int puan = v.getQuality() * 10 - Math.min(v.getLatency(), 500) / 10;
                if (v.isNetworkConnectionRequired()) puan -= 2000;
                if (yer.getCountry().length() > 0 && yer.getCountry().equalsIgnoreCase(l.getCountry())) puan += 20;
                if (simdiki != null && v.getName().equals(simdiki.getName())) puan += 15;   // eşitlikte varsayılan ses kalır
                if (puan > enPuan) { enPuan = puan; en = v; }
            }
            if (en != null && (simdiki == null || !en.getName().equals(simdiki.getName()))) okuyucu.setVoice(en);
        } catch (Throwable ignored) {
        }
    }

    @JavascriptInterface
    public void sus() {
        if (!guvenli) return;
        ekran.ui.post(() -> { try { if (okuyucu != null) okuyucu.stop(); } catch (Throwable ignored) { } });
    }

    /* ---------------- telefon bildirimleri ---------------- */

    @JavascriptInterface
    public void bildirimIzni() {
        if (!guvenli) return;
        ekran.ui.post(ekran::bildirimIzniIste);
    }

    /** Telefon bildirim izni var mı (Android 13+). */
    @JavascriptInterface
    public boolean bildirimDurum() {
        return guvenli && BildirimIscisi.izinVar(ekran.getApplicationContext());
    }

    /** Uygulamanın bildirim ayarları sayfasını açar (izin reddedildiyse buradan açılır). */
    @JavascriptInterface
    public void bildirimAyarlari() {
        if (!guvenli) return;
        ekran.ui.post(() -> {
            try {
                android.content.Intent i = new android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ekran.getPackageName());
                ekran.startActivity(i);
            } catch (Throwable t) {
                try {
                    ekran.startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + ekran.getPackageName())));
                } catch (Throwable ignored) { }
            }
        });
    }

    /** Uygulama açıkken gelen yeni bildirimi telefonun bildirim paneline de koyar. */
    @JavascriptInterface
    public void bildirimGoster(String baslik, String metin, String ac) {
        if (!guvenli || baslik == null || baslik.isEmpty()) return;
        String b = baslik.length() > 80 ? baslik.substring(0, 80) : baslik;
        String m = metin == null ? "" : (metin.length() > 120 ? metin.substring(0, 120) : metin);
        String a = "mesaj".equals(ac) ? "mesaj" : "bildirim";
        BildirimIscisi.goster(ekran.getApplicationContext(), "mesaj".equals(a) ? BildirimIscisi.NO_MESAJ : BildirimIscisi.NO_BILDIRIM, b, m, a);
    }

    /* ---------------- sabah bildirimi, widget, paylaşım ---------------- */

    /** Sabah bildirimi ve widget için hazırlanan öneri (sayfa her açılış/kapanışta günceller). */
    @JavascriptInterface
    public void sabahAyarla(final String json) {
        if (!guvenli || json == null || json.length() > 3_200_000) return;
        try {
            final JSONObject o = new JSONObject(json);
            new Thread(() -> Sabah.ayarla(ekran.getApplicationContext(), o)).start();
        } catch (Exception ignored) {
        }
    }

    @JavascriptInterface
    public boolean widgetVar() {
        if (!guvenli) return false;
        try {
            android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(ekran);
            int[] l = m.getAppWidgetIds(new android.content.ComponentName(ekran, Sabah.Widget.class));
            return l != null && l.length > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    @JavascriptInterface
    public boolean widgetEklenebilir() {
        if (!guvenli || android.os.Build.VERSION.SDK_INT < 26) return false;
        try {
            android.appwidget.AppWidgetManager m = ekran.getSystemService(android.appwidget.AppWidgetManager.class);
            return m != null && m.isRequestPinAppWidgetSupported();
        } catch (Throwable t) {
            return false;
        }
    }

    @JavascriptInterface
    public void widgetEkle() {
        if (!guvenli) return;
        ekran.ui.post(ekran::widgetEkle);
    }

    /** Play'de puanlama penceresi (uygulama içinde). */
    @JavascriptInterface
    public void puanIste(final String req) {
        if (!guvenli || !istekGecerli(req)) return;
        ekran.ui.post(() -> ekran.puanIste(req));
    }

    /** Metni WhatsApp'ta ya da paylaşım menüsünde paylaşır. */
    @JavascriptInterface
    public void metinPaylas(final String metin, final String hedef) {
        if (!guvenli || metin == null || metin.isEmpty() || metin.length() > 1000) return;
        final String h = "whatsapp".equals(hedef) ? "whatsapp" : "";
        ekran.ui.post(() -> ekran.metinPaylas(metin, h));
    }

    /** Bildirime dokunarak açıldıysa bir kez "mesaj" ya da "bildirim" döner. */
    @JavascriptInterface
    public String acilacak() {
        if (!guvenli) return "";
        String a = ekran.acilacak;
        ekran.acilacak = "";
        return a == null ? "" : a;
    }

    /* ---------------- konum ---------------- */

    @JavascriptInterface
    public void konum(final String req) {
        if (!guvenli || !istekGecerli(req)) return;
        ekran.ui.post(() -> ekran.konumBaslat(req));
    }

    @JavascriptInterface
    public void konumAyarlari() {
        if (!guvenli) return;
        ekran.ui.post(ekran::konumAyarlariAc);
    }

    /* ---------------- ses ---------------- */

    @JavascriptInterface
    public void dinle(final String req, final String dil) {
        if (!guvenli || !istekGecerli(req)) return;
        final String d = dil != null && dil.matches("[a-zA-Z-]{2,10}") ? dil : "tr-TR";
        ekran.ui.post(() -> ekran.sesBaslat(req, d));
    }

    /* ---------------- görüntü etiketleme (ML Kit, cihaz içi) ---------------- */

    @JavascriptInterface
    public void etiketle(final String req, final String b64) {
        if (!guvenli || !istekGecerli(req)) return;
        if (b64 == null || b64.isEmpty() || b64.length() > EN_FAZLA_RESIM) {
            gonder(req, false, "hata", "boyut");
            return;
        }
        new Thread(() -> {
            try {
                byte[] veri = Base64.decode(b64, Base64.DEFAULT);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(veri, 0, veri.length, o);
                if (o.outWidth <= 0 || o.outHeight <= 0 || o.outWidth > 4096 || o.outHeight > 4096) {
                    gonder(req, false, "hata", "olcu");
                    return;
                }
                o.inJustDecodeBounds = false;
                Bitmap bmp = BitmapFactory.decodeByteArray(veri, 0, veri.length, o);
                if (bmp == null) {
                    gonder(req, false, "hata", "coz");
                    return;
                }
                synchronized (this) {
                    if (etiketleyici == null) {
                        etiketleyici = ImageLabeling.getClient(new ImageLabelerOptions.Builder().setConfidenceThreshold(0.3f).build());
                    }
                }
                etiketleyici.process(InputImage.fromBitmap(bmp, 0))
                        .addOnSuccessListener(etiketler -> {
                            JSONArray a = new JSONArray();
                            try {
                                for (ImageLabel l : etiketler) {
                                    JSONObject j = new JSONObject();
                                    j.put("t", l.getText());
                                    j.put("c", Math.round(l.getConfidence() * 100) / 100.0);
                                    a.put(j);
                                }
                            } catch (Exception ignored) {
                            }
                            gonder(req, true, "etiketler", a);
                        })
                        /* model telefona henüz inmediyse (Play dışından kurulumda ilk kullanım) "model", diğer hatalar "islem" */
                        .addOnFailureListener(e -> gonder(req, false, "hata",
                                e instanceof MlKitException && ((MlKitException) e).getErrorCode() == MlKitException.UNAVAILABLE ? "model" : "islem"));
            } catch (Throwable t) {
                gonder(req, false, "hata", "coz");
            }
        }).start();
    }

    /* ---------------- Kombinle modeli (kendi kıyafet tanıma modelimiz, cihaz içi) ---------------- */

    /** APK'da eğitilmiş model var mı. */
    @JavascriptInterface
    public boolean modelVar() {
        return guvenli && KombinleModeli.dosyaVar(ekran.getApplicationContext());
    }

    @JavascriptInterface
    public void modelTani(final String req, final String b64) {
        if (!guvenli || !istekGecerli(req)) return;
        if (b64 == null || b64.isEmpty() || b64.length() > EN_FAZLA_RESIM) {
            gonder(req, false, "hata", "boyut");
            return;
        }
        MODEL_SIRA.execute(() -> {
            try {
                synchronized (this) {
                    if (model == null) model = new KombinleModeli(ekran.getApplicationContext());
                }
                if (!model.hazirla()) {
                    gonder(req, false, "hata", "model-yok");
                    return;
                }
                byte[] veri = Base64.decode(b64, Base64.DEFAULT);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(veri, 0, veri.length, o);
                if (o.outWidth <= 0 || o.outHeight <= 0 || o.outWidth > 4096 || o.outHeight > 4096) {
                    gonder(req, false, "hata", "olcu");
                    return;
                }
                int ornek = 1;
                while (Math.max(o.outWidth, o.outHeight) / (ornek * 2) >= 448) ornek *= 2;
                o.inJustDecodeBounds = false;
                o.inSampleSize = ornek;
                Bitmap bmp = BitmapFactory.decodeByteArray(veri, 0, veri.length, o);
                if (bmp == null) {
                    gonder(req, false, "hata", "coz");
                    return;
                }
                JSONObject sonuc = model.tani(bmp);
                // boydan/üzerinde çekilmiş fotoğraf mı? (yüz varsa uygulama hangi parçanın ekleneceğini sorar)
                try { sonuc.put("yuz", yuzSay(bmp)); } catch (Throwable ignored) { }
                // parça haritası (varsa): boydan fotoğraftaki parçaların kutuları, internetsiz
                try {
                    synchronized (this) {
                        if (parca == null && KombinleParca.dosyaVar(ekran.getApplicationContext())) parca = new KombinleParca(ekran.getApplicationContext());
                    }
                    if (parca != null && parca.hazirla()) sonuc.put("parcalar", parca.parcala(bmp));
                } catch (Throwable ignored) { }
                bmp.recycle();
                gonder(req, true, "sonuc", sonuc);
            } catch (Throwable t) {
                gonder(req, false, "hata", "model");
            }
        });
    }

    /* Android'in yerleşik yüz bulucusu (ek kütüphane gerekmez); en fazla 3 yüz sayar */
    private static int yuzSay(Bitmap kaynak) {
        Bitmap b = null;
        try {
            int w = kaynak.getWidth() & ~1, h = kaynak.getHeight();
            if (w < 32 || h < 32) return 0;
            float o = Math.min(1f, 480f / Math.max(w, h));
            int gw = Math.max(32, Math.round(w * o)) & ~1, gh = Math.max(32, Math.round(h * o));
            b = Bitmap.createBitmap(gw, gh, Bitmap.Config.RGB_565);
            new android.graphics.Canvas(b).drawBitmap(kaynak, null, new android.graphics.Rect(0, 0, gw, gh), new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
            android.media.FaceDetector.Face[] yuzler = new android.media.FaceDetector.Face[3];
            int n = new android.media.FaceDetector(gw, gh, 3).findFaces(b, yuzler);
            int guvenli = 0;
            for (int i = 0; i < n; i++) if (yuzler[i] != null && yuzler[i].confidence() >= 0.3f) guvenli++;
            return guvenli;
        } catch (Throwable t) {
            return 0;
        } finally {
            if (b != null) b.recycle();
        }
    }

    /* ---------------- telefonun çözebildiği ama sayfanın çözemediği resimler (HEIC/HEIF) JPEG'e ---------------- */

    @JavascriptInterface
    public void jpegYap(final String req, final String b64) {
        if (!guvenli || !istekGecerli(req)) return;
        if (b64 == null || b64.isEmpty() || b64.length() > 24 * 1024 * 1024) {
            gonder(req, false, "hata", "boyut");
            return;
        }
        new Thread(() -> {
            try {
                byte[] veri = Base64.decode(b64, Base64.DEFAULT);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(veri, 0, veri.length, o);
                if (o.outWidth <= 0 || o.outHeight <= 0 || o.outWidth > 20000 || o.outHeight > 20000) {
                    gonder(req, false, "hata", "olcu");
                    return;
                }
                int ornek = 1;
                while (Math.max(o.outWidth, o.outHeight) / ornek > 2400) ornek *= 2;
                o.inJustDecodeBounds = false;
                o.inSampleSize = ornek;
                Bitmap bmp = BitmapFactory.decodeByteArray(veri, 0, veri.length, o);
                if (bmp == null) {
                    gonder(req, false, "hata", "coz");
                    return;
                }
                ByteArrayOutputStream cikti = new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.JPEG, 88, cikti);
                bmp.recycle();
                gonder(req, true, "jpeg", Base64.encodeToString(cikti.toByteArray(), Base64.NO_WRAP));
            } catch (Throwable t) {
                gonder(req, false, "hata", "coz");
            }
        }).start();
    }

    /* ---------------- arka plan silme (ML Kit konu ayırma) ---------------- */

    @JavascriptInterface
    public void arkaSil(final String req, final String b64) {
        if (!guvenli || !istekGecerli(req)) return;
        if (b64 == null || b64.isEmpty() || b64.length() > 8 * 1024 * 1024) {
            gonder(req, false, "hata", "boyut");
            return;
        }
        new Thread(() -> {
            try {
                byte[] veri = Base64.decode(b64, Base64.DEFAULT);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(veri, 0, veri.length, o);
                if (o.outWidth <= 0 || o.outHeight <= 0 || o.outWidth > 4096 || o.outHeight > 4096) {
                    gonder(req, false, "hata", "olcu");
                    return;
                }
                o.inJustDecodeBounds = false;
                Bitmap bmp = BitmapFactory.decodeByteArray(veri, 0, veri.length, o);
                if (bmp == null) {
                    gonder(req, false, "hata", "coz");
                    return;
                }
                synchronized (this) {
                    if (ayirici == null) {
                        ayirici = SubjectSegmentation.getClient(new SubjectSegmenterOptions.Builder().enableForegroundBitmap().build());
                    }
                }
                ayirici.process(InputImage.fromBitmap(bmp, 0))
                        .addOnSuccessListener(sonuc -> new Thread(() -> {
                            try {
                                Bitmap on = sonuc.getForegroundBitmap();
                                if (on == null) {
                                    gonder(req, false, "hata", "bos");
                                    return;
                                }
                                ByteArrayOutputStream cikti = new ByteArrayOutputStream();
                                on.compress(Bitmap.CompressFormat.PNG, 100, cikti);
                                gonder(req, true, "png", Base64.encodeToString(cikti.toByteArray(), Base64.NO_WRAP));
                            } catch (Throwable t) {
                                gonder(req, false, "hata", "png");
                            }
                        }).start())
                        .addOnFailureListener(e -> gonder(req, false, "hata", "model"));
            } catch (Throwable t) {
                gonder(req, false, "hata", "coz");
            }
        }).start();
    }

    /* ---------------- Kombinle sunucusu (yapay zekâ, topluluk) ---------------- */

    @JavascriptInterface
    public boolean yzVar() {
        return guvenli && Sunucu.hazir();
    }

    /** Yalnızca paylaşım görsellerini göstermek için; anahtar içermez. */
    @JavascriptInterface
    public String sunucu() {
        return guvenli && Sunucu.hazir() ? Sunucu.ADRES : "";
    }

    @JavascriptInterface
    public void oturumAyarla(final String belirtec) {
        if (!guvenli) return;
        Sunucu.oturumYaz(ekran.getApplicationContext(), belirtec);
    }

    @JavascriptInterface
    public boolean oturumVar() {
        return guvenli && Sunucu.oturumVar(ekran.getApplicationContext());
    }

    @JavascriptInterface
    public void api(final String req, final String yol, final String govde) {
        if (!guvenli || !istekGecerli(req)) return;
        if (!Sunucu.hazir()) { gonder(req, false, "hata", "kurulu-degil"); return; }
        if (!Sunucu.yolGecerli(yol) || !Sunucu.govdeGecerli(govde)) { gonder(req, false, "hata", "girdi"); return; }
        AG.execute(() -> {
            try {
                JSONObject s = Sunucu.gonder(ekran.getApplicationContext(), yol, govde);
                int durum = s.optInt("durum");
                JSONObject o = new JSONObject();
                o.put("req", req);
                o.put("ok", durum >= 200 && durum < 300);
                o.put("durum", durum);
                o.put("veri", s.optJSONObject("veri"));
                gonder(o);
            } catch (Throwable t) {
                gonder(req, false, "hata", "ag");
            }
        });
    }

    /* ---------------- dosya kaydetme ---------------- */

    @JavascriptInterface
    public void dosyaKaydet(final String req, final String ad, final String tur, final String b64) {
        if (!guvenli || !istekGecerli(req)) return;
        if (b64 == null || b64.length() > EN_FAZLA_DOSYA) {
            gonder(req, false, "hata", "boyut");
            return;
        }
        final String temizAd = ad == null ? "kombinle.json" : ad.replaceAll("[^A-Za-z0-9._-]", "_");
        final String temizTur = "application/json".equals(tur) ? tur : "application/octet-stream";
        byte[] veri;
        try {
            veri = Base64.decode(b64, Base64.DEFAULT);
        } catch (Exception e) {
            gonder(req, false, "hata", "coz");
            return;
        }
        final byte[] v = veri;
        ekran.ui.post(() -> ekran.kaydetBaslat(req, temizAd, temizTur, v));
    }

    /* ---------------- satın alma ---------------- */

    @JavascriptInterface
    public void odemeSorgula(final String req, final String idler) {
        if (!guvenli || !istekGecerli(req)) return;
        odeme.sorgula(req, idler);
    }

    @JavascriptInterface
    public void odemeAl(final String req, final String id) {
        if (!guvenli || !istekGecerli(req)) return;
        ekran.ui.post(() -> odeme.al(req, id));
    }

    @JavascriptInterface
    public String odemeSahip() {
        return guvenli ? odeme.sahipJson() : "[]";
    }

    @JavascriptInterface
    public int jetonTeslim() {
        return guvenli ? odeme.jetonTeslim() : 0;
    }

    @JavascriptInterface
    public int oneCikarTeslim() {
        return guvenli ? odeme.oneCikarTeslim() : 0;
    }

    /** Aboneliği iptal etme / yönetme sayfası (Play Store) */
    @JavascriptInterface
    public void aboneligiYonet() {
        if (!guvenli) return;
        final android.net.Uri u = android.net.Uri.parse("https://play.google.com/store/account/subscriptions?package=" + ekran.getPackageName());
        ekran.ui.post(() -> ekran.disariAc(u));
    }

    /* Reklam ve bağlantılar: yalnız https adresleri tarayıcıda açılır */
    @JavascriptInterface
    public void ac(final String adres) {
        if (!guvenli || adres == null || adres.length() > 300) return;
        if (!adres.matches("^https://[A-Za-z0-9.-]+\\.[A-Za-z]{2,}(/[^\\s\"'<>]*)?$")) return;
        final android.net.Uri u = android.net.Uri.parse(adres);
        ekran.ui.post(() -> ekran.disariAc(u));
    }

    @JavascriptInterface
    public void odemeGeriYukle(final String req) {
        if (!guvenli || !istekGecerli(req)) return;
        odeme.geriYukle(req);
    }

    /* ---------------- Kombinle kamerası (CameraX) ---------------- */

    /** Kamerayı açar. secenek: {mod, modlar[], tek, etiket{...}} (metinler sayfanın dilinden). */
    @JavascriptInterface
    public void kameraAc(final String req, final String secenek) {
        if (!guvenli || !istekGecerli(req)) return;
        final String s = secenek == null || secenek.length() > 20000 ? "{}" : secenek;
        ekran.ui.post(() -> ekran.kameraBaslat(req, s));
    }

    /** Çekilen fotoğrafı base64 JPEG olarak verir (yalnız uygulamanın kamera klasöründen). */
    @JavascriptInterface
    public String kameraDosya(final String yol) {
        if (!guvenli || yol == null || yol.length() > 400) return "";
        try {
            java.io.File klasor = new java.io.File(ekran.getCacheDir(), "kamera").getCanonicalFile();
            java.io.File f = new java.io.File(yol).getCanonicalFile();
            if (!klasor.equals(f.getParentFile()) || !f.getName().matches("kare_[0-9_]+\\.jpg") || !f.isFile() || f.length() > 12_000_000) return "";
            byte[] b = new byte[(int) f.length()];
            try (java.io.FileInputStream g = new java.io.FileInputStream(f)) {
                int o = 0, n;
                while (o < b.length && (n = g.read(b, o, b.length - o)) > 0) o += n;
            }
            return Base64.encodeToString(b, Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }

    /** Kamera klasörünü boşaltır (fotoğraflar sayfaya alındıktan sonra). */
    @JavascriptInterface
    public void kameraTemizle() {
        if (!guvenli) return;
        ekran.kameraKlasoruTemizle();
    }

    /* ---------------- Keşfet'te AdMob reklamı ---------------- */

    @JavascriptInterface
    public boolean admobVar() {
        return guvenli && ekran.reklamci != null;
    }

    /** Akıştaki reklam yuvalarının yeri: {gizli, ust, alt, liste:[{id,x,y,w,h}]} */
    @JavascriptInterface
    public void admobYer(final String json) {
        if (!guvenli || json == null || json.length() > 8000) return;
        final JSONObject o;
        try {
            o = new JSONObject(json);
        } catch (Exception e) {
            return;
        }
        ekran.ui.post(() -> {
            if (ekran.reklamci != null) ekran.reklamci.yerler(o);
        });
    }

    @JavascriptInterface
    public boolean admobGizlilikGerekli() {
        return guvenli && ekran.reklamci != null && ekran.reklamci.gizlilikGerekli();
    }

    @JavascriptInterface
    public void admobGizlilik() {
        if (!guvenli) return;
        ekran.ui.post(() -> {
            if (ekran.reklamci != null) ekran.reklamci.gizlilikAc();
        });
    }

    /** Sayfaya istek dışı bir olay gönderir (ör. reklam yüklendi). */
    void olay(String ad, JSONObject detay) {
        if (!ad.matches("[a-z]{3,20}")) return;
        final String js = "window.dispatchEvent(new CustomEvent('" + ad + "',{detail:" + detay + "}))";
        ekran.ui.post(() -> {
            try {
                if (ekran.web != null) ekran.web.evaluateJavascript(js, null);
            } catch (Throwable ignored) {
            }
        });
    }

    /* ---------------- sayfaya yanıt ---------------- */

    void gonder(String req, boolean ok, String anahtar, Object deger) {
        JSONObject o = new JSONObject();
        try {
            o.put("req", req);
            o.put("ok", ok);
            if (anahtar != null) o.put(anahtar, deger);
        } catch (Exception ignored) {
        }
        gonder(o);
    }

    void gonder(JSONObject detay) {
        final String js = "window.dispatchEvent(new CustomEvent('kbyerel',{detail:" + detay + "}))";
        ekran.ui.post(() -> {
            try {
                if (ekran.web != null) ekran.web.evaluateJavascript(js, null);
            } catch (Throwable ignored) {
            }
        });
    }

    void kapat() {
        odeme.kapat();
        try { if (okuyucu != null) { okuyucu.stop(); okuyucu.shutdown(); } } catch (Throwable ignored) { }
        try {
            if (etiketleyici != null) etiketleyici.close();
            if (ayirici != null) ayirici.close();
        } catch (Throwable ignored) {
        }
        final KombinleModeli m = model;
        if (m != null) MODEL_SIRA.execute(m::kapat);
        final KombinleParca pm = parca;
        if (pm != null) MODEL_SIRA.execute(pm::kapat);
    }
}
