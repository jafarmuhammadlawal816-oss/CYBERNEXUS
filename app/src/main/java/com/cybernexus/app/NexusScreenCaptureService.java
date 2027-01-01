package com.cybernexus.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * Keeps an explicitly user-approved MediaProjection session in the required
 * foreground-service state before MainActivity calls getMediaProjection().
 */
public final class NexusScreenCaptureService extends Service {
    private static final String CHANNEL_ID = "nexus_screen_capture";
    private static final int NOTIFICATION_ID = 7331;
    private static volatile Runnable readyCallback;

    public static void startWhenReady(Context context, Runnable callback) {
        readyCallback = callback;
        Intent intent = new Intent(context, NexusScreenCaptureService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "NEXUS screen sharing",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Shown while NEXUS analyses a screen capture you approved.");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        Notification notification = builder
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("NEXUS screen awareness")
                .setContentText("Capturing the screen you approved")
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        Runnable callback = readyCallback;
        readyCallback = null;
        if (callback != null) callback.run();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        readyCallback = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
