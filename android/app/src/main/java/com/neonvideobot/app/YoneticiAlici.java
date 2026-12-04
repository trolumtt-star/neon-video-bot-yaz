package com.neonvideobot.app;

import android.app.admin.DeviceAdminReceiver;

/**
 * Cihaz yönetimi izni: sadece "ekranı kilitle" yetkisi istenir.
 * Paylaşım için ekran kapalıyken açıldıysa, iş bitince ekran tekrar kilitlenir.
 */
public class YoneticiAlici extends DeviceAdminReceiver { }
