package com.benim.kombinle;

import android.content.Context;

import com.google.android.gms.common.moduleinstall.ModuleInstall;
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions;

/**
 * Arka plan silme modeli (ML Kit konu ayırma) Google Play hizmetlerinden ayrıca iner.
 * Play'den kurulumda kurulumla birlikte iner; APK ile kurulumda ilk kullanımda inmeye başlar ve o ilk deneme başarısız olur.
 * Uygulama açılınca indirme baştan istenir, böylece kullanıcı "Arka planı sil"e dokunduğunda model hazırdır.
 */
final class ModelIndir {
    private ModelIndir() {
    }

    static void arkaPlanModeli(Context ctx) {
        try {
            final SubjectSegmenter ayirici = SubjectSegmentation.getClient(
                    new SubjectSegmenterOptions.Builder().enableForegroundBitmap().build());
            ModuleInstall.getClient(ctx.getApplicationContext())
                    .installModules(ModuleInstallRequest.newBuilder().addApi(ayirici).build())
                    .addOnCompleteListener(t -> {
                        try { ayirici.close(); } catch (Throwable ignored) { }
                    });
        } catch (Throwable ignored) {
            // Play hizmetleri yoksa ya da eskiyse: ilk kullanımda inmeye devam eder
        }
    }
}
