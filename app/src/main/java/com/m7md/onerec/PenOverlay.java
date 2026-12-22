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
        final int[] colors = {
                Color.parseColor("#FFFF3B30"), // red
                Color.parseColor("#FFFFD60A"), // yellow
                Color.parseColor("#FF32D74B"), // green
                Color.parseColor("#FF0A84FF"), // blue
                Color.parseColor("#FFFFFFFF"), // white
                Color.parseColor("#FF000000")  // black
        };
        final int[] widths = {dp(3), dp(6), dp(10), dp(16)};

        int selColor = prefs.getInt("color", colors[0]);
        int selWidth = prefs.getInt("width", widths[1]);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(14), dp(20), dp(6));

        TextView title = new TextView(ctx);
        title.setText("Pen");
        title.setTextSize(18f);
        root.addView(title);

        final PenView preview = new PenView(ctx);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(64));
        pp.topMargin = dp(10);
        preview.setLayoutParams(pp);
        GradientDrawable pbg = new GradientDrawable();
        pbg.setColor(Color.parseColor("#3DFFFFFF"));
        pbg.setCornerRadius(dp(10));
        preview.setBackground(pbg);
        preview.setPreview(true);
        preview.setColor(selColor);
        preview.setStrokeWidth(selWidth);
        root.addView(preview);

        TextView colorLabel = new TextView(ctx);
        colorLabel.setText("Colour");
        colorLabel.setPadding(0, dp(14), 0, dp(6));
        root.addView(colorLabel);

        final LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final java.util.List<View> swatches = new ArrayList<>();
        for (final int c : colors) {
            View swatch = new View(ctx);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(44), dp(44));
            p.rightMargin = dp(10);
            swatch.setLayoutParams(p);
            swatch.setTag(c);
            swatch.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selColorSet(preview, swatches, c);
                    prefs.edit().putInt("color", c).apply();
                    if (view != null) {
                        view.setColor(c);
                    }
                }
            });
            swatches.add(swatch);
            row.addView(swatch);
        }
        root.addView(row);

        TextView widthLabel = new TextView(ctx);
        widthLabel.setText("Thickness");
        widthLabel.setPadding(0, dp(16), 0, dp(6));
        root.addView(widthLabel);

        final LinearLayout row2 = new LinearLayout(ctx);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        final java.util.List<View> dots = new ArrayList<>();
        for (final int w : widths) {
            View cell = new View(ctx);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(48), dp(48));
            p.rightMargin = dp(14);
            cell.setLayoutParams(p);
            cell.setTag(w);
            cell.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selWidthSet(preview, dots, w);
                    prefs.edit().putInt("width", w).apply();
                    if (view != null) {
                        view.setStrokeWidth(w);
                    }
                }
            });
            dots.add(cell);
            row2.addView(cell);
        }
        root.addView(row2);

        paintSwatches(swatches, selColor);
        paintDots(dots, selWidth, selColor);

        AlertDialog.Builder b = new AlertDialog.Builder(new android.view.ContextThemeWrapper(
                ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert));
        b.setView(root);
        b.setPositiveButton("Done", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) { d.dismiss(); }
        });
        AlertDialog dialog = b.create();
        dialog.setCanceledOnTouchOutside(true);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setType(Build.VERSION.SDK_INT >= 26
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE);
        }
        dialog.show();
    }

    private void selColorSet(PenView preview, java.util.List<View> swatches, int c) {
        preview.setColor(c);
        paintSwatches(swatches, c);
        paintDots(null, -1, c);
    }

    private void selWidthSet(PenView preview, java.util.List<View> dots, int w) {
        preview.setStrokeWidth(w);
        paintDots(dots, w, -1);
    }

    private void paintSwatches(java.util.List<View> swatches, int selected) {
        for (View v : swatches) {
            int c = (Integer) v.getTag();
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(c);
            boolean on = c == selected;
            g.setStroke(on ? dp(4) : dp(1),
                    on ? Color.parseColor("#FFFFFFFF") : Color.parseColor("#40FFFFFF"));
            v.setBackground(g);
            v.setAlpha(on ? 1f : 0.8f);
            v.setScaleX(on ? 1.12f : 1f);
            v.setScaleY(on ? 1.12f : 1f);
        }
    }

    private void paintDots(java.util.List<View> dots, int selectedWidth, int color) {
        if (dots == null) {
            return;
        }
        for (View v : dots) {
            int w = (Integer) v.getTag();
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            boolean on = w == selectedWidth;
            ring.setColor(Color.parseColor("#00000000"));
            ring.setStroke(on ? dp(3) : dp(1),
                    on ? Color.parseColor("#FFFFFFFF") : Color.parseColor("#33FFFFFF"));
            v.setBackground(ring);
            v.setForeground(null);
            GradientDrawable line = new GradientDrawable();
            line.setShape(GradientDrawable.RECTANGLE);
            int lw = dp(30), lh = Math.max(dp(2), w);
            line.setCornerRadius(lh / 2f);
            line.setColor(color == -1 ? Color.parseColor("#FFEDEDED") : color);
            int l = (dp(48) - lw) / 2, t = (dp(48) - lh) / 2;
            v.setForeground(new android.graphics.drawable.InsetDrawable(line, l, t, l, t));
        }
    }

    private android.graphics.drawable.Drawable dotDrawable(int size, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        android.graphics.drawable.InsetDrawable in =
                new android.graphics.drawable.InsetDrawable(g, (dp(48) - size) / 2, (dp(48) - size) / 2, (dp(48) - size) / 2, (dp(48) - size) / 2);
        return in;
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
        private boolean previewMode;

        PenView(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            setBackgroundColor(Color.TRANSPARENT);
        }

        void setColor(int c) { color = c; invalidate(); }

        void setPreview(boolean p) { previewMode = p; }

        void setStrokeWidth(float w) { width = w; invalidate(); }

        void clear() {
            strokes.clear();
            current = null;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (previewMode) {
                paint.setColor(color);
                paint.setStrokeWidth(width);
                Path p = new Path();
                float h = getHeight();
                p.moveTo(getWidth() * 0.08f, h * 0.7f);
                p.cubicTo(getWidth() * 0.3f, h * 0.05f, getWidth() * 0.45f, h * 0.95f, getWidth() * 0.62f, h * 0.5f);
                p.cubicTo(getWidth() * 0.75f, h * 0.2f, getWidth() * 0.85f, h * 0.6f, getWidth() * 0.92f, h * 0.35f);
                canvas.drawPath(p, paint);
                return;
            }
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
