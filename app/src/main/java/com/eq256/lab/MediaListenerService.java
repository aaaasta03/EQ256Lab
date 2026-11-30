package com.eq256.lab;

import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.service.notification.NotificationListenerService;
import android.util.Log;

import java.util.List;

/** Shows media-session activity for diagnostics. It does not expose other apps' audio-session IDs. */
public class MediaListenerService extends NotificationListenerService {
    private static final String TAG = "EQ256MediaListener";

    @Override public void onListenerConnected() {
        super.onListenerConnected();
        refreshMediaSessions();
    }

    @Override public void onListenerDisconnected() {
        EqPrefs.writeMediaSummary(this, "Notification listener disconnected.");
        super.onListenerDisconnected();
    }

    @Override public void onNotificationPosted(android.service.notification.StatusBarNotification sbn) {
        refreshMediaSessions();
    }

    @Override public void onNotificationRemoved(android.service.notification.StatusBarNotification sbn) {
        refreshMediaSessions();
    }

    private void refreshMediaSessions() {
        try {
            MediaSessionManager manager = getSystemService(MediaSessionManager.class);
            if (manager == null) return;
            List<MediaController> sessions = manager.getActiveSessions(
                    new android.content.ComponentName(this, MediaListenerService.class));
            StringBuilder summary = new StringBuilder("Media sessions visible to notification listener: ");
            summary.append(sessions.size());
            for (MediaController controller : sessions) {
                summary.append("\n• ").append(controller.getPackageName());
                if (controller.getPlaybackState() != null) {
                    summary.append(" — state ").append(controller.getPlaybackState().getState());
                }
            }
            EqPrefs.writeMediaSummary(this, summary.toString());
        } catch (SecurityException e) {
            Log.w(TAG, "Notification-listener access is not enabled", e);
        } catch (Throwable t) {
            Log.e(TAG, "Unable to inspect media sessions", t);
        }
    }
}
