package com.m7md.onerec;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;

/**
 * The floating panel. Vertical, top to bottom: drag handle, microphone, pause/resume,
 * stop and save. The state is carried by the icon itself (bars vs triangle, mic vs
 * slashed mic), so it reads without relying on colour. Its position is remembered.
 */
public class OverlayPanel {

    public interface Listener {
        void onStop();
        void onTogglePause();
        void onToggleMic();
        void onTogglePen();
        void onPenOptions();
    }

    private final Context ctx;
    private final Listener listener;
    private final WindowManager wm;
    private final boolean micAvailable;
    private final SharedPreferences prefs;
    private LinearLayout root;
    private WindowManager.LayoutParams lp;
    private ImageView pauseBtn;
    private ImageView micBtn;
    private ImageView penBtn;

    public OverlayPanel(Context ctx, Listener listener, boolean micAvailable) {
        this.ctx = ctx;
        this.listener = listener;
        this.micAvailable = micAvailable;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        this.prefs = ctx.getSharedPreferences("panel", Context.MODE_PRIVATE);
    }

    public void show() {
        int pad = dp(4);
        root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#D91C1C1C"));
        bg.setCornerRadius(dp(24));
        root.setBackground(bg);

        ImageView grip = icon(R.drawable.ic_grip_h, "Drag the panel", dp(34), dp(14));
        grip.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = lp.x;
                        startY = lp.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        lp.x = startX + (int) (e.getRawX() - downX);
                        lp.y = startY + (int) (e.getRawY() - downY);
                        wm.updateViewLayout(root, lp);
                        return true;
                    case MotionEvent.ACTION_UP:
                        prefs.edit().putInt("x", lp.x).putInt("y", lp.y).apply();
                        return true;
                    default:
                        return false;
                }
            }
        });

        micBtn = icon(R.drawable.ic_mic, "Microphone on", dp(34), dp(34));
        micBtn.setEnabled(micAvailable);
        micBtn.setAlpha(micAvailable ? 1f : 0.35f);
        micBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onToggleMic(); }
        });

        penBtn = icon(R.drawable.ic_pen, "Draw on the screen", dp(34), dp(34));
        penBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onTogglePen(); }
        });
        penBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                listener.onPenOptions();
                return true;
            }
        });

        pauseBtn = icon(R.drawable.ic_pause, "Pause", dp(34), dp(34));
        pauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onTogglePause(); }
        });

        ImageView stop = icon(R.drawable.ic_stop, "Stop and save", dp(34), dp(34));
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onStop(); }
        });

        root.addView(grip);
        root.addView(micBtn);
        root.addView(penBtn);
        root.addView(pauseBtn);
        root.addView(stop);

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = prefs.getInt("x", dp(10));
        lp.y = prefs.getInt("y", dp(96));
        wm.addView(root, lp);
    }

    public void setPaused(boolean p) {
        if (pauseBtn != null) {
            pauseBtn.setImageResource(p ? R.drawable.ic_play : R.drawable.ic_pause);
            pauseBtn.setContentDescription(p ? "Resume" : "Pause");
        }
    }

    public void setMuted(boolean m) {
        if (micBtn != null) {
            micBtn.setImageResource(m ? R.drawable.ic_mic_off : R.drawable.ic_mic);
            micBtn.setContentDescription(m ? "Microphone off" : "Microphone on");
        }
    }

    public void setDrawing(boolean on) {
        if (penBtn != null) {
            penBtn.setImageResource(on ? R.drawable.ic_pen_on : R.drawable.ic_pen);
            penBtn.setContentDescription(on ? "Drawing on, tap to erase" : "Draw on the screen");
        }
    }

    public void hide() {
        try {
            if (root != null) {
                wm.removeView(root);
            }
        } catch (Throwable ignored) {
        }
        root = null;
    }

    private ImageView icon(int res, String description, int w, int h) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(res);
        iv.setContentDescription(description);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(dp(7), dp(7), dp(7), dp(7));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        iv.setLayoutParams(p);
        return iv;
    }

    private int dp(int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density);
    }
}
