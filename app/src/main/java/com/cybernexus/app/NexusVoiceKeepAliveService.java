package com.cybernexus.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/** Keeps the user-started NEXUS voice session eligible for microphone access while another app is visible. */
public final class NexusVoiceKeepAliveService extends Service {
    private static final String CHANNEL_ID = "nexus_voice_link";
    private static final int NOTIFICATION_ID = 7401;

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "NEXUS voice link", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Shows when the user-started NEXUS voice command session is active.");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        Notification notification = builder
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("NEXUS voice link active")
                .setContentText("NEXUS is listening for your commands while you use other apps.")
                .setOngoing(true)
                .build();
        startForeground(NOTIFICATION_ID, notification);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
