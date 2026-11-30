package com.eq256.lab;

import android.app.Activity;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.audiofx.AudioEffect;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public class MainActivity extends Activity {
    private TextView backendStatus;
    private TextView sessionStatus;
    private TextView mediaSessionSummary;
    private TextView selectedBandLabel;
    private TextView serviceStatus;
    private SeekBar gainSeek;
    private SeekBar preampSeek;
    private TextView preampLabel;
    private EqGraphView graph;
    private float[] gains;
    private boolean suppressSeekCallback = false;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        gains = EqPrefs.readGains(this);
        buildUi();
        refreshStatus();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(18), dp(18), dp(28));
        page.setBackgroundColor(0xFF0B1017);
        scroll.addView(page);

        TextView title = text("EQ256 Lab", 30, 0xFFF2F6FC, true);
        page.addView(title);
        TextView subtitle = text("Wavelet-style session equalizer · profile editor 0.2", 13, 0xFF9AAABD, false);
        page.addView(subtitle, margin(0, 2, 0, 16));

        backendStatus = cardText(page, "NATIVE DSP TEST", "Not tested yet");
        addButton(page, "Run native 256-band test", v -> runNativeTest());
        TextView note = text("This test creates a silent test AudioTrack session, attaches a 256-band DynamicsProcessing effect, checks band 256, then releases it. It does not modify other apps' audio.", 12, 0xFFAAB7C7, false);
        page.addView(note, margin(0, 6, 0, 12));

        addSection(page, "SYSTEM SESSION MODE");
        serviceStatus = cardText(page, "SERVICE", "Stopped");
        LinearLayout serviceButtons = horizontal(page);
        addButton(serviceButtons, "Start system EQ", v -> startServiceCompat(new Intent(this, EqualizerService.class)));
        addButton(serviceButtons, "Stop", v -> {
            stopService(new Intent(this, EqualizerService.class));
            refreshStatus();
        });
        page.addView(serviceButtons, margin(0, 0, 0, 8));
        TextView sessionNote = text("The service listens for standard OPEN/CLOSE_AUDIO_EFFECT_CONTROL_SESSION broadcasts. Only apps that publish usable session events can be attached in this prototype.", 12, 0xFFAAB7C7, false);
        page.addView(sessionNote, margin(0, 0, 0, 12));

        addSection(page, "MEDIA SESSION VISIBILITY");
        sessionStatus = cardText(page, "LAST SESSION STATUS", EqPrefs.readStatus(this));
        mediaSessionSummary = cardText(page, "VISIBLE MEDIA CONTROLLERS", EqPrefs.readMediaSummary(this));
        addButton(page, "Enable notification-listener access", v -> {
            try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
            catch (Exception e) { toast("Notification-listener settings unavailable on this build."); }
        });
        TextView nlsNote = text("This access can list active media-controller apps for diagnostics. It does not itself reveal their audio-session IDs or apply EQ.", 12, 0xFFAAB7C7, false);
        page.addView(nlsNote, margin(0, 5, 0, 12));

        addSection(page, "1024-POINT PROFILE EDITOR");
        TextView editorNote = text("Create a high-resolution response curve and export it as Wavelet's fixed 127-frequency GraphicEQ profile. These 1024 points are editor samples, not 1024 live DSP filters.", 12, 0xFFB8C4D2, false);
        page.addView(editorNote, margin(0, 0, 0, 4));
        addButton(page, "Open 1024-point EQ editor", v ->
                startActivity(new Intent(this, ProfileEditorActivity.class)));

        addSection(page, "256-BAND GRAPHIC EQUALIZER");
        TextView eqNote = text("256 logarithmic crossover bands · 20 Hz–20 kHz · ±12 dB · stereo stage", 12, 0xFFB8C4D2, false);
        page.addView(eqNote, margin(0, 0, 0, 8));
        graph = new EqGraphView(this);
        graph.setValues(gains);
        graph.setListener((index, gain, finished) -> {
            gains[index] = gain;
            EqPrefs.writeGain(this, index, gain);
            updateSelectedBand(index, gain);
            sendBandUpdate(index, gain);
        });
        page.addView(graph, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(230)));
        selectedBandLabel = text("Band 128", 16, 0xFFF2F6FC, true);
        page.addView(selectedBandLabel, margin(0, 10, 0, 4));
        gainSeek = new SeekBar(this);
        gainSeek.setMax(240);
        gainSeek.setProgress(120);
        gainSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (suppressSeekCallback || !fromUser) return;
                int index = graph.getSelectedIndex();
                float gain = progress / 10f - 12f;
                gains[index] = gain;
                EqPrefs.writeGain(MainActivity.this, index, gain);
                graph.setValues(gains);
                updateSelectedBand(index, gain);
                sendBandUpdate(index, gain);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        page.addView(gainSeek);
        preampLabel = text("Preamp  ·  " + String.format(Locale.US, "%+.1f dB", EqPrefs.readPreamp(this)), 14, 0xFFE0E8F2, true);
        page.addView(preampLabel, margin(0, 10, 0, 2));
        preampSeek = new SeekBar(this);
        preampSeek.setMax(300);
        preampSeek.setProgress(Math.round((EqPrefs.readPreamp(this) + 24f) * 10f));
        preampSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                float value = progress / 10f - 24f;
                EqPrefs.writePreamp(MainActivity.this, value);
                preampLabel.setText("Preamp  ·  " + String.format(Locale.US, "%+.1f dB", value));
                Intent intent = new Intent(MainActivity.this, EqualizerService.class)
                        .setAction(EqualizerService.ACTION_SET_PREAMP)
                        .putExtra(EqualizerService.EXTRA_GAIN, value);
                startServiceCompat(intent);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        page.addView(preampSeek);
        LinearLayout eqButtons = horizontal(page);
        addButton(eqButtons, "Reset selected", v -> setBand(graph.getSelectedIndex(), 0f));
        addButton(eqButtons, "Flat all", v -> {
            EqPrefs.reset(this);
            EqPrefs.writePreamp(this, 0f);
            gains = EqPrefs.readGains(this);
            graph.setValues(gains);
            updateSelectedBand(graph.getSelectedIndex(), 0f);
            if (preampSeek != null) preampSeek.setProgress(240);
            if (preampLabel != null) preampLabel.setText("Preamp  ·  +0.0 dB");
            sendFlatCommand();
        });
        page.addView(eqButtons, margin(0, 4, 0, 14));

        addSection(page, "MANUAL SESSION TEST");
        TextView manualNote = text("Optional diagnostic only. Supply an audio-session ID obtained from a permitted test/player integration. Arbitrary IDs may fail; do not guess session IDs.", 12, 0xFFAAB7C7, false);
        page.addView(manualNote, margin(0, 0, 0, 8));
        EditText sessionIdInput = new EditText(this);
        sessionIdInput.setSingleLine(true);
        sessionIdInput.setHint("Audio session ID");
        sessionIdInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        sessionIdInput.setTextColor(0xFFF2F6FC);
        sessionIdInput.setHintTextColor(0xFF718096);
        sessionIdInput.setPadding(dp(12), dp(8), dp(12), dp(8));
        sessionIdInput.setBackgroundColor(0xFF1A2431);
        page.addView(sessionIdInput, margin(0, 0, 0, 8));
        addButton(page, "Attach EQ to this session", v -> {
            String value = sessionIdInput.getText().toString().trim();
            try {
                int id = Integer.parseInt(value);
                Intent service = new Intent(this, EqualizerService.class)
                        .setAction(EqualizerService.ACTION_MANUAL_ATTACH)
                        .putExtra(EqualizerService.EXTRA_SESSION_ID, id);
                startServiceCompat(service);
                toast("Manual attach requested for session " + id);
            } catch (NumberFormatException e) { toast("Enter a valid numeric session ID."); }
        });

        addSection(page, "ADB PERMISSION PREPARATION");
        String grant = "adb shell pm grant com.eq256.lab.debug android.permission.DUMP";
        addButton(page, "Copy optional DUMP grant command", v -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("DUMP grant command", grant));
            toast("ADB command copied. DUMP is not used by enhanced discovery in this prototype.");
        });
        TextView dumpNote = text("Do not grant DUMP yet unless you are testing intentionally. The current build does not use it to enumerate audio sessions. If installed as a release build, the package name changes to com.eq256.lab.", 12, 0xFFFFC879, false);
        page.addView(dumpNote, margin(0, 6, 0, 0));

        setContentView(scroll);
    }

    private void runNativeTest() {
        backendStatus.setText("NATIVE DSP TEST\nTesting 256-band effect creation…");
        new Thread(() -> {
            String result = Eq256Engine.runNative256Test();
            runOnUiThread(() -> backendStatus.setText("NATIVE DSP TEST\n" + result));
        }, "eq256-native-test").start();
    }

    private void sendBandUpdate(int index, float gain) {
        Intent intent = new Intent(this, EqualizerService.class)
                .setAction(EqualizerService.ACTION_SET_BAND)
                .putExtra(EqualizerService.EXTRA_INDEX, index)
                .putExtra(EqualizerService.EXTRA_GAIN, gain);
        startServiceCompat(intent);
    }

    private void sendFlatCommand() {
        Intent reset = new Intent(this, EqualizerService.class).setAction(EqualizerService.ACTION_RESET);
        startServiceCompat(reset);
        Intent preamp = new Intent(this, EqualizerService.class)
                .setAction(EqualizerService.ACTION_SET_PREAMP)
                .putExtra(EqualizerService.EXTRA_GAIN, 0f);
        startServiceCompat(preamp);
    }

    private void startServiceCompat(Intent intent) {
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
        else startService(intent);
    }

    private void setBand(int index, float gain) {
        gains[index] = gain;
        EqPrefs.writeGain(this, index, gain);
        graph.setValues(gains);
        updateSelectedBand(index, gain);
        sendBandUpdate(index, gain);
    }

    private void updateSelectedBand(int index, float gain) {
        if (selectedBandLabel != null) {
            selectedBandLabel.setText(String.format(Locale.US, "Band %d  ·  %.1f Hz  ·  %+.1f dB",
                    index + 1, Eq256Engine.displayFrequencyHz(index), gain));
        }
        if (gainSeek != null) {
            suppressSeekCallback = true;
            gainSeek.setProgress(Math.round((gain + 12f) * 10f));
            suppressSeekCallback = false;
        }
    }

    private void refreshStatus() {
        if (serviceStatus != null) {
            boolean running = isServiceRunningByPreference();
            serviceStatus.setText("SERVICE\n" + (running ? "Started (confirm persistent notification)" : "Check service using Start system EQ"));
        }
        if (sessionStatus != null) sessionStatus.setText("LAST SESSION STATUS\n" + EqPrefs.readStatus(this));
        if (mediaSessionSummary != null) mediaSessionSummary.setText("VISIBLE MEDIA CONTROLLERS\n" + EqPrefs.readMediaSummary(this));
        if (graph != null) graph.setValues(EqPrefs.readGains(this));
    }

    private boolean isServiceRunningByPreference() {
        String status = EqPrefs.readStatus(this);
        return status.startsWith("System EQ service is running") || status.startsWith("ATTACHED:") || status.startsWith("Already attached");
    }

    private TextView cardText(LinearLayout parent, String heading, String value) {
        TextView view = text(heading + "\n" + value, 13, 0xFFE0E8F2, false);
        view.setPadding(dp(12), dp(11), dp(12), dp(11));
        view.setBackgroundColor(0xFF18212D);
        parent.addView(view, margin(0, 6, 0, 8));
        return view;
    }

    private void addSection(LinearLayout parent, String title) {
        TextView heading = text(title, 12, 0xFF59D6B3, true);
        heading.setLetterSpacing(0.08f);
        parent.addView(heading, margin(0, 12, 0, 2));
    }

    private LinearLayout horizontal(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private void addButton(LinearLayout parent, String label, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(13f);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                parent.getOrientation() == LinearLayout.HORIZONTAL ? 0 : LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        if (parent.getOrientation() == LinearLayout.HORIZONTAL) lp.weight = 1f;
        lp.topMargin = dp(3);
        lp.bottomMargin = dp(3);
        lp.rightMargin = parent.getOrientation() == LinearLayout.HORIZONTAL ? dp(6) : 0;
        parent.addView(button, lp);
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(null, android.graphics.Typeface.BOLD);
        return tv;
    }

    private LinearLayout.LayoutParams margin(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return lp;
    }

    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
    private void toast(String value) { Toast.makeText(this, value, Toast.LENGTH_LONG).show(); }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
        if (graph != null && selectedBandLabel != null) {
            int selected = graph.getSelectedIndex();
            updateSelectedBand(selected, gains[selected]);
        }
    }
}
