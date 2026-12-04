package com.neonvideobot.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Telefon yeniden başlayınca, uygulama güncellenince ya da saat değişince paylaşım alarmını yeniden kurar. */
public class AcilisAlici extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        OtoPaylasim.planla(c);
    }
}
