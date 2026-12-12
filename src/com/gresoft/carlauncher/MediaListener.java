package com.gresoft.carlauncher;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Permite al launcher leer las sesiones multimedia activas (lo que suena) y la notificacion de navegacion
 * de Waze / Google Maps (proxima maniobra y tiempo restante).
 */
public class MediaListener extends NotificationListenerService {

    @Override
    public void onListenerConnected() {
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification s : all) NavFeed.get().posted(s);
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        NavFeed.get().posted(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        NavFeed.get().removed(sbn);
    }
}
