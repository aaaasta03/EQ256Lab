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

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 1024-point response-curve editor.
 * These are editable interpolation points, NOT 1024 independent DSP filters.
 * Export is resampled to Wavelet's documented fixed 127-frequency GraphicEQ grid.
 */
public class ProfileEditorActivity extends Activity {
    private static final int N = 1024;
    private static final int CREATE_FILE = 41;
    private static final String PREF = "eq1024_editor";
    private static final String FREQS =
        "20,21,22,23,24,26,27,29,30,32,34,36,38,40,43,45,48,50,53,56,59,63,66,70,74,78,83,87,92,97,103,109,115,121,128,136,143,151,160,169,178,188,199,210,222,235,248,262,277,292,309,326,345,364,385,406,429,453,479,506,534,565,596,630,665,703,743,784,829,875,924,977,1032,1090,1151,1216,1284,1357,1433,1514,1599,1689,1784,1885,1991,2103,2221,2347,2479,2618,2766,2921,3086,3260,3443,3637,3842,4058,4287,4528,4783,5052,5337,5637,5955,6290,6644,7018,7414,7831,8272,8738,9230,9749,10298,10878,11490,12137,12821,13543,14305,15110,15961,16860,17809,18812,19871";
    private static final int[] WAVELET_FREQS = parseFreqs();
    private final float[] values = new float[N];
    private int selected = 512;
    private CurveView curve;
    private TextView readout;
    private SeekBar gain;

    private static int[] parseFreqs() {
        String[] p = FREQS.split(",");
        int[] a = new int[p.length];
        for (int i=0;i<p.length;i++) a[i]=Integer.parseInt(p[i]);
        return a;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        load();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20,24,20,24);
        root.setBackgroundColor(0xFF0B1017);

        TextView title = label("1024-POINT PROFILE EDITOR", 24, 0xFFF2F6FC, true);
        root.addView(title);
        TextView note = label("20 Hz–20 kHz · logarithmic · editable response curve", 13, 0xFF9AAABD, false);
        root.addView(note);

        curve = new CurveView();
        root.addView(curve, new LinearLayout.LayoutParams(-1, 0, 1));

        readout = label("", 16, 0xFF62E5C2, true);
        root.addView(readout);
        gain = new SeekBar(this);
        gain.setMax(240);
        gain.setProgress(120);
        gain.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s,int p,boolean user) {
                if (!user) return;
                values[selected] = p / 10f - 12f;
                save(); updateReadout(); curve.invalidate();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(gain);

        LinearLayout row = new LinearLayout(this);
        Button flat = new Button(this); flat.setText("Flat");
        flat.setOnClickListener(v -> { for(int i=0;i<N;i++) values[i]=0; save(); updateReadout(); curve.invalidate(); });
        Button reset = new Button(this); reset.setText("Reset point");
        reset.setOnClickListener(v -> { values[selected]=0; save(); updateReadout(); curve.invalidate(); });
        row.addView(flat,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(reset,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(row);

        Button export = new Button(this); export.setText("Export Wavelet GraphicEQ (127 points)");
        export.setOnClickListener(v -> exportWavelet());
        root.addView(export);

        TextView foot = label("1024 points are curve-control samples, not 1024 live filters. Export resamples the curve onto Wavelet's fixed 127 frequencies.", 12, 0xFFAAB7C7, false);
        root.addView(foot);
        setContentView(root);
        updateReadout();
    }

    private TextView label(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if(bold)t.setTypeface(null,1); t.setPadding(0,8,0,8); return t;
    }

    private double freqAt(int index) {
        return 20.0 * Math.pow(1000.0, index/(double)(N-1));
    }
    private void updateReadout() {
        float g=values[selected];
        readout.setText(String.format(Locale.US,"Point %d / %d   ·   %.1f Hz   ·   %+.1f dB",
            selected+1,N,freqAt(selected),g));
        gain.setProgress(Math.max(0,Math.min(240,Math.round((g+12)*10))));
    }
    private void load() {
        SharedPreferences p=getSharedPreferences(PREF,MODE_PRIVATE);
        String s=p.getString("curve","");
        if(s.isEmpty()) return;
        String[] a=s.split(",");
        for(int i=0;i<Math.min(N,a.length);i++) try { values[i]=Math.max(-12,Math.min(12,Float.parseFloat(a[i]))); } catch(Exception ignored) {}
    }
    private void save() {
        StringBuilder b=new StringBuilder();
        for(int i=0;i<N;i++){if(i>0)b.append(',');b.append(values[i]);}
        getSharedPreferences(PREF,MODE_PRIVATE).edit().putString("curve",b.toString()).apply();
    }

    private float sampleAt(double hz) {
        double pos = Math.log(hz/20.0)/Math.log(1000.0)*(N-1);
        pos=Math.max(0,Math.min(N-1,pos));
        int lo=(int)Math.floor(pos), hi=Math.min(N-1,lo+1);
        double t=pos-lo;
        return (float)(values[lo]*(1-t)+values[hi]*t);
    }
    private void exportWavelet() {
        StringBuilder out=new StringBuilder("GraphicEQ: ");
        for(int i=0;i<WAVELET_FREQS.length;i++) {
            if(i>0)out.append("; ");
            int f=WAVELET_FREQS[i];
            out.append(f).append(' ').append(String.format(Locale.US,"%.2f",sampleAt(f)));
        }
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE,"EQ256Lab-1024pt-Wavelet.txt");
        pendingExport=out.toString();
        startActivityForResult(intent,CREATE_FILE);
    }
    private String pendingExport;
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==CREATE_FILE && result==RESULT_OK && data!=null && data.getData()!=null) {
            try(OutputStream os=getContentResolver().openOutputStream(data.getData())) {
                os.write(pendingExport.getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this,"Wavelet-compatible 127-point profile exported",Toast.LENGTH_LONG).show();
            } catch(Exception e) { Toast.makeText(this,"Export failed: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
        }
    }

    private class CurveView extends View {
        private final Paint p=new Paint(3);
        private float downX,downY;
        CurveView(){super(ProfileEditorActivity.this);setBackgroundColor(0xFF111821);}
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c); float w=getWidth(),h=getHeight();
            p.setColor(0xFF344252);p.setStrokeWidth(1);
            for(int i=0;i<=4;i++){float y=h*i/4f;c.drawLine(0,y,w,y,p);}
            p.setColor(0xFF62E5C2);p.setStrokeWidth(3);p.setStyle(Paint.Style.STROKE);
            Path path=new Path();
            for(int i=0;i<N;i++){float x=w*i/(N-1f);float y=h*(12-values[i])/24f;if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}
            c.drawPath(path,p);p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            float sx=w*selected/(N-1f), sy=h*(12-values[selected])/24f;
            c.drawCircle(sx,sy,7,p);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if(e.getAction()==MotionEvent.ACTION_DOWN || e.getAction()==MotionEvent.ACTION_MOVE) {
                selected=Math.max(0,Math.min(N-1,Math.round(e.getX()/Math.max(1,getWidth())*(N-1))));
                float g=12f-24f*e.getY()/Math.max(1,getHeight());
                values[selected]=Math.max(-12,Math.min(12,g));
                save();updateReadout();invalidate();return true;
            }
            return true;
        }
    }
}
