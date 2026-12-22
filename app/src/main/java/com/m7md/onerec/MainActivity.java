package com.m7md.onerec;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The app screen: status, the two permission gates, and the controls. */
public class MainActivity extends Activity {

    public static final String ACTION_STATE = "com.m7md.onerec.action.STATE";

    private TextView status;
    private TextView hints;
    private Button startBtn;
    private Button stopBtn;
    private Button pauseBtn;
    private Button micBtn;
    private BroadcastReceiver receiver;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("OneRec");
        title.setTextSize(26f);
        title.setPadding(0, 0, 0, dp(4));
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("A screen recorder for Samsung phones that do not ship Samsung's own.\n"
                + "Quick Settings tile + floating panel: stop and save, pause/resume, microphone on or off.");
        sub.setTextSize(14f);
        sub.setPadding(0, 0, 0, dp(18));
        root.addView(sub);

        status = new TextView(this);
        status.setTextSize(16f);
        status.setPadding(0, 0, 0, dp(14));
        root.addView(status);

        startBtn = button("Start recording");
        startBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, ConsentActivity.class));
            }
        });
        root.addView(startBtn);

        stopBtn = button("Stop and save");
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                send(RecorderService.ACTION_STOP);
            }
        });
        root.addView(stopBtn);

        pauseBtn = button("Pause");
        pauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                send(RecorderService.ACTION_TOGGLE_PAUSE);
            }
        });
        root.addView(pauseBtn);

        micBtn = button("Microphone: on");
        micBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                send(RecorderService.ACTION_TOGGLE_MIC);
            }
        });
        root.addView(micBtn);

        Button overlay = button("Allow the floating panel (Display over other apps)");
        overlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 23) {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                }
            }
        });
        root.addView(overlay);

        Button penOptions = button("Pen colour and thickness");
        penOptions.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new PenOverlay(MainActivity.this).showOptions();
            }
        });
        root.addView(penOptions);

        Button qs = button("How to put it in the Quick Settings panel");
        qs.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 33) {
                    try {
                        android.app.StatusBarManager sbm =
                                (android.app.StatusBarManager) getSystemService(Context.STATUS_BAR_SERVICE);
                        sbm.requestAddTileService(new android.content.ComponentName(MainActivity.this, RecorderTile.class),
                                "OneRec", android.graphics.drawable.Icon.createWithResource(
                                        MainActivity.this, R.drawable.ic_tile),
                                java.util.concurrent.Executors.newSingleThreadExecutor(),
                                new java.util.function.Consumer<Integer>() {
                                    @Override public void accept(Integer r) { }
                                });
                        return;
                    } catch (Throwable ignored) {
                    }
                }
                hints.setText("Open the panel, tap the pencil (Edit buttons), find OneRec and drag it in.");
            }
        });
        root.addView(qs);

        hints = new TextView(this);
        hints.setTextSize(13f);
        hints.setPadding(0, dp(18), 0, 0);
        root.addView(hints);

        setContentView(scroll);
        refresh();
    }

    private void send(String action) {
        startService(new Intent(this, RecorderService.class).setAction(action));
        status.postDelayed(new Runnable() {
            @Override public void run() { refresh(); }
        }, 300);
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(10);
        b.setLayoutParams(p);
        return b;
    }

    @Override
    protected void onResume() {
        super.onResume();
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { refresh(); }
        };
        registerReceiver(receiver, new IntentFilter(ACTION_STATE), Context.RECEIVER_NOT_EXPORTED);
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (receiver != null) {
            unregisterReceiver(receiver);
            receiver = null;
        }
    }

    private void refresh() {
        boolean rec = RecorderService.isRecording();
        boolean paused = RecorderService.isPaused();
        boolean muted = RecorderService.isMuted();
        status.setText(rec ? (paused ? "Recording - paused" : "Recording now") : "Not recording");
        pauseBtn.setText(paused ? "Resume" : "Pause");
        micBtn.setText(muted ? "Microphone: off" : "Microphone: on");
        for (Button b : new Button[]{stopBtn, pauseBtn, micBtn}) {
            b.setEnabled(rec);
            b.setAlpha(rec ? 1f : 0.4f);
        }
        startBtn.setEnabled(!rec);
        startBtn.setAlpha(rec ? 0.4f : 1f);

        StringBuilder sb = new StringBuilder();
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            sb.append("- The floating panel needs \"Display over other apps\".\n");
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            sb.append("- Without the microphone permission it records video only.\n");
        }
        sb.append("- Recordings land in the Gallery, in Movies/OneRec.\n");
        sb.append("- Android asks for capture permission every time a recording starts. "
                + "Only a recorder built into the firmware escapes that prompt.\n");
        sb.append("- The panel is dragged by its handle. Top to bottom: microphone, pen, pause/resume, stop and save.");
        sb.append("\n- Tap the pen to draw on the screen while recording; tap it again to erase and give touch back. Long-press it for colour and thickness.");
        hints.setText(sb.toString());
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
