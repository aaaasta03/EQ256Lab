package com.eq256.lab;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.Uri;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.eq256.lab.eq.GraphicEqCodec;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * High-resolution response-curve editor.
 * 1024 points are curve-control samples, not 1024 independent playback filters.
 */
public class ProfileEditorActivity extends Activity {
    private static final int N = GraphicEqCodec.EDITOR_POINT_COUNT;
    private static final int CREATE_FILE = 41;
    private static final int OPEN_FILE = 42;
    private static final String PREF = "eq1024_editor";
    // Fixed 127-frequency GraphicEQ grid used by this project's Wavelet export target.
    private static final String FREQS =
        "20,21,22,23,24,26,27,29,30,32,34,36,38,40,43,45,48,50,53,56,59,63,66,70,74,78,83,87,92,97,103,109,115,121,128,136,143,151,160,169,178,188,199,210,222,235,248,262,277,292,309,326,345,364,385,406,429,453,479,506,534,565,596,630,665,703,743,784,829,875,924,977,1032,1090,1151,1216,1284,1357,1433,1514,1599,1689,1784,1885,1991,2103,2221,2347,2479,2618,2766,2921,3086,3260,3443,3637,3842,4058,4287,4528,4783,5052,5337,5637,5955,6290,6644,7018,7414,7831,8272,8738,9230,9749,10298,10878,11490,12137,12821,13543,14305,15110,15961,16860,17809,18812,19871";
    private static final double[] WAVELET_FREQS = parseFrequencies();

    private final float[] values = new float[N];
    private int selected = N / 2;
    private CurveView curve;
    private TextView readout;
    private SeekBar gain;
    private String pendingExport;

    private static double[] parseFrequencies() {
        String[] parts = FREQS.split(",");
        if (parts.length != GraphicEqCodec.WAVELET_EXPORT_POINT_COUNT) {
            throw new IllegalStateException("Expected exactly 127 export frequencies, got " + parts.length);
        }
        double[] result = new double[parts.length];
        for (int i = 0; i < parts.length; i++) result[i] = Double.parseDouble(parts[i]);
        return result;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        load();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20, 24, 20, 24);
        root.setBackgroundColor(0xFF0B1017);

        TextView title = label("1024-POINT PROFILE EDITOR", 24, 0xFFF2F6FC, true);
        root.addView(title);
        root.addView(label("20 Hz–20 kHz · logarithmic frequency scale · ±24 dB", 13, 0xFF9AAABD, false));

        curve = new CurveView();
        root.addView(curve, new LinearLayout.LayoutParams(-1, 0, 1));

        readout = label("", 16, 0xFF62E5C2, true);
        root.addView(readout);
        gain = new SeekBar(this);
        gain.setMax(480);
        gain.setProgress(240);
        gain.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (!user) return;
                values[selected] = p / 10f - 24f;
                save();
                updateReadout();
                curve.invalidate();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        root.addView(gain);

        LinearLayout row = new LinearLayout(this);
        Button flat = new Button(this);
        flat.setText("Flat");
        flat.setOnClickListener(v -> {
            for (int i = 0; i < N; i++) values[i] = 0;
            save(); updateReadout(); curve.invalidate();
        });
        Button reset = new Button(this);
        reset.setText("Reset point");
        reset.setOnClickListener(v -> {
            values[selected] = 0;
            save(); updateReadout(); curve.invalidate();
        });
        row.addView(flat, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(reset, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(row);

        Button importButton = new Button(this);
        importButton.setText("Import GraphicEQ text");
        importButton.setOnClickListener(v -> openGraphicEq());
        root.addView(importButton);

        Button export = new Button(this);
        export.setText("Export Wavelet GraphicEQ (127 points)");
        export.setOnClickListener(v -> exportWavelet());
        root.addView(export);

        root.addView(label("Export contains 127 frequency/gain pairs. The 1024 editor samples are interpolated in logarithmic-frequency space; they do not become 1024 playback filters.", 12, 0xFFAAB7C7, false));
        setContentView(root);
        updateReadout();
    }

    private TextView label(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(null, 1);
        t.setPadding(0, 8, 0, 8);
        return t;
    }

    private double freqAt(int index) {
        return 20.0 * Math.pow(1000.0, index / (double) (N - 1));
    }

    private void updateReadout() {
        float g = values[selected];
        readout.setText(String.format(Locale.US, "Point %d / %d   ·   %.1f Hz   ·   %+.1f dB",
                selected + 1, N, freqAt(selected), g));
        gain.setProgress(Math.max(0, Math.min(480, Math.round((g + 24) * 10))));
    }

    private void load() {
        String s = getSharedPreferences(PREF, MODE_PRIVATE).getString("curve", "");
        if (s.isEmpty()) return;
        String[] a = s.split(",");
        for (int i = 0; i < Math.min(N, a.length); i++) {
            try { values[i] = Math.max(-24, Math.min(24, Float.parseFloat(a[i]))); }
            catch (Exception ignored) { }
        }
    }

    private void save() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < N; i++) {
            if (i > 0) b.append(',');
            b.append(values[i]);
        }
        getSharedPreferences(PREF, MODE_PRIVATE).edit().putString("curve", b.toString()).apply();
    }

    private GraphicEqCodec.Profile currentProfile() {
        double[] gains = new double[N];
        for (int i = 0; i < N; i++) gains[i] = values[i];
        return GraphicEqCodec.flatProfile().withGains(gains);
    }

    private void openGraphicEq() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/*");
        startActivityForResult(intent, OPEN_FILE);
    }

    private void importGraphicEq(Uri uri) throws Exception {
        String text;
        try (InputStream in = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (in == null) throw new IllegalStateException("Unable to open selected file.");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            text = out.toString(StandardCharsets.UTF_8.name());
        }
        GraphicEqCodec.Profile profile = GraphicEqCodec.parseGraphicEq(text);
        double[] imported = profile.gainsDb();
        for (int i = 0; i < N; i++) values[i] = (float) imported[i];
        save();
        updateReadout();
        curve.invalidate();
    }

    private void exportWavelet() {
        pendingExport = GraphicEqCodec.exportGraphicEq(currentProfile(), WAVELET_FREQS);
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, "EQ256Lab-1024pt-Wavelet.txt");
        startActivityForResult(intent, CREATE_FILE);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        if (request == OPEN_FILE) {
            try {
                importGraphicEq(data.getData());
                Toast.makeText(this, "GraphicEQ imported and interpolated to 1024 editor points", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        } else if (request == CREATE_FILE) {
            try (OutputStream os = getContentResolver().openOutputStream(data.getData())) {
                if (os == null) throw new IllegalStateException("Unable to open destination.");
                os.write(pendingExport.getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this, "127-point GraphicEQ profile exported", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    private class CurveView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int lastIndex = -1;
        private float lastGain;

        CurveView() {
            super(ProfileEditorActivity.this);
            setBackgroundColor(0xFF111821);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            paint.setColor(0xFF344252);
            paint.setStrokeWidth(1);
            for (int i = 0; i <= 4; i++) {
                float y = h * i / 4f;
                canvas.drawLine(0, y, w, y, paint);
            }
            paint.setColor(0xFF62E5C2);
            paint.setStrokeWidth(3);
            paint.setStyle(Paint.Style.STROKE);
            Path path = new Path();
            for (int i = 0; i < N; i++) {
                float x = w * i / (N - 1f);
                float y = h * (24 - values[i]) / 48f;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFFFFF);
            float sx = w * selected / (N - 1f);
            float sy = h * (24 - values[selected]) / 48f;
            canvas.drawCircle(sx, sy, 7, paint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            float width = Math.max(1, getWidth());
            float height = Math.max(1, getHeight());
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                lastIndex = pointIndex(event.getX(), width);
                lastGain = pointGain(event.getY(), height);
                values[lastIndex] = lastGain;
                selected = lastIndex;
                save(); updateReadout(); invalidate();
                return true;
            }
            if (event.getAction() == MotionEvent.ACTION_MOVE && lastIndex >= 0) {
                int nextIndex = pointIndex(event.getX(), width);
                float nextGain = pointGain(event.getY(), height);
                int steps = Math.max(1, Math.abs(nextIndex - lastIndex));
                for (int step = 1; step <= steps; step++) {
                    float t = step / (float) steps;
                    int index = lastIndex + Math.round((nextIndex - lastIndex) * t);
                    values[index] = lastGain + (nextGain - lastGain) * t;
                }
                lastIndex = nextIndex;
                lastGain = nextGain;
                selected = nextIndex;
                save(); updateReadout(); invalidate();
                return true;
            }
            if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                lastIndex = -1;
                return true;
            }
            return true;
        }

        private int pointIndex(float x, float width) {
            return Math.max(0, Math.min(N - 1, Math.round(x / width * (N - 1))));
        }

        private float pointGain(float y, float height) {
            return Math.max(-24, Math.min(24, 24f - 48f * y / height));
        }
    }
}
