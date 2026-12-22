package com.m7md.onerec;

import android.content.Context;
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
 * The floating panel: three icon buttons and a grip. Stop, pause/resume, microphone.
 * The state is carried by the icon itself (bars vs triangle, mic vs mic with a slash),
 * so it reads without relying on colour.
 */
public class OverlayPanel {

    public interface Listener {
        void onStop();
        void onTogglePause();
        void onToggleMic();
    }

    private final Context ctx;
    private final Listener listener;
    private final WindowManager wm;
    private final boolean micAvailable;
    private LinearLayout root;
    private WindowManager.LayoutParams lp;
    private ImageView pauseBtn;
    private ImageView micBtn;

    public OverlayPanel(Context ctx, Listener listener, boolean micAvailable) {
        this.ctx = ctx;
        this.listener = listener;
        this.micAvailable = micAvailable;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    public void show() {
        int pad = dp(4);
        root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#D91C1C1C"));
        bg.setCornerRadius(dp(26));
        root.setBackground(bg);

        ImageView grip = icon(R.drawable.ic_grip, "Move the panel");
        ((LinearLayout.LayoutParams) grip.getLayoutParams()).width = dp(14);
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
                    default:
                        return false;
                }
            }
        });

        ImageView stop = icon(R.drawable.ic_stop, "Stop and save");
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onStop(); }
        });

        pauseBtn = icon(R.drawable.ic_pause, "Pause");
        pauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onTogglePause(); }
        });

        micBtn = icon(R.drawable.ic_mic, "Microphone on");
        micBtn.setEnabled(micAvailable);
        micBtn.setAlpha(micAvailable ? 1f : 0.35f);
        micBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listener.onToggleMic(); }
        });

        root.addView(grip);
        root.addView(stop);
        root.addView(pauseBtn);
        root.addView(micBtn);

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
        lp.x = dp(12);
        lp.y = dp(96);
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

    public void hide() {
        try {
            if (root != null) {
                wm.removeView(root);
            }
        } catch (Throwable ignored) {
        }
        root = null;
    }

    private ImageView icon(int res, String description) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(res);
        iv.setContentDescription(description);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(dp(9), dp(9), dp(9), dp(9));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(38), dp(38));
        iv.setLayoutParams(p);
        iv.setBackground(ripple());
        return iv;
    }

    private GradientDrawable ripple() {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Color.parseColor("#00000000"));
        return g;
    }

    private int dp(int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density);
    }
}
