package com.m7md.onerec;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * A full-screen transparent layer for drawing on top of whatever is being recorded.
 * While drawing is on it takes every touch, so strokes follow the finger. While it is
 * off it is not touchable at all and touches go to the app underneath.
 * The panel window is added after this one, so the panel buttons keep working either way.
 */
public class PenOverlay {

    private final Context ctx;
    private final WindowManager wm;
    private final SharedPreferences prefs;
    private PenView view;
    private WindowManager.LayoutParams lp;
    private boolean drawing;

    public PenOverlay(Context ctx) {
        this.ctx = ctx;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        this.prefs = ctx.getSharedPreferences("pen", Context.MODE_PRIVATE);
    }

    public void add() {
        if (view != null) {
            return;
        }
        view = new PenView(ctx);
        view.setColor(prefs.getInt("color", Color.parseColor("#FFFF3B30")));
        view.setStrokeWidth(prefs.getInt("width", dp(6)));
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        wm.addView(view, lp);
    }

    public boolean isDrawing() {
        return drawing;
    }

    /** Turns drawing on, or turns it off and erases everything drawn so far. */
    public void toggle() {
        if (view == null) {
            return;
        }
        drawing = !drawing;
        if (drawing) {
            lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        } else {
            lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            view.clear();
        }
        try {
            wm.updateViewLayout(view, lp);
        } catch (Throwable ignored) {
        }
    }

    public void showOptions() {
        if (view == null) {
            return;
        }
        final int[] colors = {
                Color.parseColor("#FFFF3B30"), // red
                Color.parseColor("#FFFFD60A"), // yellow
                Color.parseColor("#FF32D74B"), // green
                Color.parseColor("#FF0A84FF"), // blue
                Color.parseColor("#FFFFFFFF"), // white
                Color.parseColor("#FF000000")  // black
        };
        final int[] widths = {dp(3), dp(6), dp(10), dp(16)};

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(16), dp(20), dp(8));

        TextView title = new TextView(ctx);
        title.setText("Pen");
        title.setTextSize(17f);
        root.addView(title);

        TextView colorLabel = new TextView(ctx);
        colorLabel.setText("Colour");
        colorLabel.setPadding(0, dp(14), 0, dp(8));
        root.addView(colorLabel);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (final int c : colors) {
            View swatch = new View(ctx);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(c);
            g.setStroke(dp(2), Color.parseColor("#66FFFFFF"));
            swatch.setBackground(g);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(38), dp(38));
            p.rightMargin = dp(12);
            swatch.setLayoutParams(p);
            swatch.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    view.setColor(c);
                    prefs.edit().putInt("color", c).apply();
                }
            });
            row.addView(swatch);
        }
        root.addView(row);

        TextView widthLabel = new TextView(ctx);
        widthLabel.setText("Thickness");
        widthLabel.setPadding(0, dp(18), 0, dp(8));
        root.addView(widthLabel);

        LinearLayout row2 = new LinearLayout(ctx);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        for (final int w : widths) {
            View dot = new View(ctx);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Color.parseColor("#FFEDEDED"));
            dot.setBackground(g);
            int size = dp(10) + w;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(size, size);
            p.rightMargin = dp(22);
            p.gravity = Gravity.CENTER_VERTICAL;
            dot.setLayoutParams(p);
            dot.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    view.setStrokeWidth(w);
                    prefs.edit().putInt("width", w).apply();
                }
            });
            row2.addView(dot);
        }
        root.addView(row2);

        AlertDialog.Builder b = new AlertDialog.Builder(new android.view.ContextThemeWrapper(
                ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert));
        b.setView(root);
        b.setPositiveButton("Done", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) { d.dismiss(); }
        });
        AlertDialog dialog = b.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setType(Build.VERSION.SDK_INT >= 26
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE);
        }
        dialog.show();
    }

    public void remove() {
        try {
            if (view != null) {
                wm.removeView(view);
            }
        } catch (Throwable ignored) {
        }
        view = null;
        drawing = false;
    }

    private int dp(int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density);
    }

    /** The drawing surface: one path per stroke, smoothed with quadratic midpoints. */
    static class PenView extends View {

        private static class Stroke {
            final Path path = new Path();
            int color;
            float width;
            float lastX, lastY;
        }

        private final ArrayList<Stroke> strokes = new ArrayList<>();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Stroke current;
        private int color = Color.RED;
        private float width = 6f;

        PenView(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            setBackgroundColor(Color.TRANSPARENT);
        }

        void setColor(int c) { color = c; }

        void setStrokeWidth(float w) { width = w; }

        void clear() {
            strokes.clear();
            current = null;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            for (Stroke s : strokes) {
                paint.setColor(s.color);
                paint.setStrokeWidth(s.width);
                canvas.drawPath(s.path, paint);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX();
            float y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    current = new Stroke();
                    current.color = color;
                    current.width = width;
                    current.path.moveTo(x, y);
                    current.lastX = x;
                    current.lastY = y;
                    strokes.add(current);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (current != null) {
                        float midX = (current.lastX + x) / 2f;
                        float midY = (current.lastY + y) / 2f;
                        current.path.quadTo(current.lastX, current.lastY, midX, midY);
                        current.lastX = x;
                        current.lastY = y;
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (current != null) {
                        current.path.lineTo(current.lastX, current.lastY);
                        current = null;
                        invalidate();
                    }
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }
    }
}
