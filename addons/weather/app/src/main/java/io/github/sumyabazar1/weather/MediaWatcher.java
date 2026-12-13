package io.github.sumyabazar1.weather;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Lets HomeLineProvider read what is playing (MediaSessionManager needs an enabled notification listener) and
 * tells the launcher to read the line again when a player's notification changes: a new track, pause or stop.
 * Enabled once over ADB: cmd notification allow_listener io.github.sumyabazar1.weather/.MediaWatcher
 */
public final class MediaWatcher extends NotificationListenerService {
    @Override public void onListenerConnected() { changed(); }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { if (isMedia(sbn)) changed(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { if (isMedia(sbn)) changed(); }

    private static boolean isMedia(StatusBarNotification sbn) {
        return sbn.getNotification().extras.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION);
    }

    private void changed() { getContentResolver().notifyChange(HomeLineProvider.URI, null); }
}
