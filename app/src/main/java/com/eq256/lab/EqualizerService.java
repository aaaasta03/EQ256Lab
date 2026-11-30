package com.eq256.lab;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import java.util.HashMap;
import java.util.Map;

public class EqualizerService extends Service {
    static final String ACTION_SET_BAND = "com.eq256.lab.SET_BAND";
    static final String ACTION_SET_PREAMP = "com.eq256.lab.SET_PREAMP";
    static final String ACTION_RESET = "com.eq256.lab.RESET";
    static final String ACTION_MANUAL_ATTACH = "com.eq256.lab.MANUAL_ATTACH";
    static final String ACTION_STOP = "com.eq256.lab.STOP";
    static final String EXTRA_INDEX = "index";
    static final String EXTRA_GAIN = "gain";
    static final String EXTRA_SESSION_ID = "session_id";
    private static final String TAG = "EQ256Service";
    private static final String CHANNEL_ID = "eq256_active";
    private static final int NOTIFICATION_ID = 2560;

    private final Map<Integer, DynamicsProcessing> activeEffects = new HashMap<>();
    private boolean receiverRegistered = false;

    private final BroadcastReceiver sessionReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            int sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1);
            String packageName = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME);
            if (AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(intent.getAction())) {
                attachSession(sessionId, packageName == null ? "unknown app" : packageName);
            } else if (AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION.equals(intent.getAction())) {
                releaseSession(sessionId, "Audio session closed: " + packageName);
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        IntentFilter filter = new IntentFilter();
        filter.addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
        filter.addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(sessionReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(sessionReceiver, filter);
        }
        receiverRegistered = true;
        EqPrefs.writeStatus(this, "System EQ service is running; waiting for compatible audio-session broadcasts.");
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        startForegroundCompat();
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_MANUAL_ATTACH.equals(action)) {
                attachSession(intent.getIntExtra(EXTRA_SESSION_ID, -1), "manual test session");
            } else if (ACTION_SET_BAND.equals(action)) {
                int index = intent.getIntExtra(EXTRA_INDEX, -1);
                float gain = intent.getFloatExtra(EXTRA_GAIN, 0f);
                if (index >= 0 && index < Eq256Engine.BAND_COUNT) {
                    for (DynamicsProcessing effect : activeEffects.values()) {
                        try { Eq256Engine.updateBand(effect, index, gain); }
                        catch (Throwable t) { Log.e(TAG, "Unable to update band " + index, t); }
                    }
                }
            } else if (ACTION_RESET.equals(action)) {
                float[] flat = EqPrefs.readGains(this);
                for (DynamicsProcessing effect : activeEffects.values()) {
                    try {
                        for (int i = 0; i < Eq256Engine.BAND_COUNT; i++) {
                            Eq256Engine.updateBand(effect, i, flat[i]);
                        }
                        effect.setInputGainAllChannelsTo(EqPrefs.readPreamp(this));
                    } catch (Throwable t) { Log.e(TAG, "Unable to reset EQ", t); }
                }
            } else if (ACTION_SET_PREAMP.equals(action)) {
                float gain = EqPrefs.clamp(intent.getFloatExtra(EXTRA_GAIN, 0f), -24f, 6f);
                for (DynamicsProcessing effect : activeEffects.values()) {
                    try { effect.setInputGainAllChannelsTo(gain); }
                    catch (Throwable t) { Log.e(TAG, "Unable to update preamp", t); }
                }
            }
        }
        return START_STICKY;
    }

    private void attachSession(int sessionId, String packageName) {
        if (sessionId <= 0) {
            EqPrefs.writeStatus(this, "Ignored invalid audio-session ID " + sessionId + " from " + packageName);
            return;
        }
        if (activeEffects.containsKey(sessionId)) {
            EqPrefs.writeStatus(this, "Already attached to session " + sessionId + " (" + packageName + ").");
            return;
        }
        DynamicsProcessing effect = null;
        try {
            effect = new DynamicsProcessing(0, sessionId,
                    Eq256Engine.createConfig(EqPrefs.readGains(this), EqPrefs.readPreamp(this)));
            int status = effect.setEnabled(true);
            if (status != AudioEffect.SUCCESS) {
                effect.release();
                EqPrefs.writeStatus(this, "Effect attach failed for " + packageName + " / session " + sessionId + " (status " + status + ").");
                return;
            }
            activeEffects.put(sessionId, effect);
            EqPrefs.writeStatus(this, "ATTACHED: " + packageName + " · audio session " + sessionId + " · 256-band configuration enabled.");
            Log.i(TAG, "Attached session " + sessionId + " from " + packageName);
        } catch (Throwable t) {
            if (effect != null) try { effect.release(); } catch (Throwable ignored) { }
            String msg = t.getMessage();
            EqPrefs.writeStatus(this, "Attach failed for " + packageName + ": " + t.getClass().getSimpleName() + (msg == null ? "" : " — " + msg));
            Log.e(TAG, "Attach failed", t);
        }
    }

    private void releaseSession(int sessionId, String note) {
        DynamicsProcessing effect = activeEffects.remove(sessionId);
        if (effect != null) {
            try { effect.release(); } catch (Throwable ignored) { }
            EqPrefs.writeStatus(this, note + " · released EQ session " + sessionId + ".");
        }
    }

    private void releaseAll() {
        for (DynamicsProcessing effect : activeEffects.values()) {
            try { effect.setEnabled(false); } catch (Throwable ignored) { }
            try { effect.release(); } catch (Throwable ignored) { }
        }
        activeEffects.clear();
    }

    private void startForegroundCompat() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("EQ256 Lab is active")
                .setContentText("Waiting for compatible audio sessions · " + activeEffects.size() + " attached")
                .setContentIntent(pending)
                .setOngoing(true)
                .build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(new NotificationChannel(
                    CHANNEL_ID, "EQ256 active audio processing", NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override public void onDestroy() {
        releaseAll();
        if (receiverRegistered) {
            try { unregisterReceiver(sessionReceiver); } catch (Throwable ignored) { }
        }
        EqPrefs.writeStatus(this, "System EQ service stopped. All attached effects were released.");
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
