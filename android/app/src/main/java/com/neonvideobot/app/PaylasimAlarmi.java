package com.neonvideobot.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Paylaşım saati gelince çalışır (dışarıya kapalı; sadece kendi alarmımız tetikler). */
public class PaylasimAlarmi extends BroadcastReceiver {
    static final String ZAMAN = "com.neonvideobot.app.PAYLASIM_ZAMANI";

    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent == null ? null : intent.getAction();
        // her durumda bir sonraki saati yeniden kur
        OtoPaylasim.planla(c);
        if (ZAMAN.equals(a) && OtoPaylasim.ayar(c).optBoolean("acik")) {
            OtoPaylasim.baslat(c, true);
        }
    }
}
