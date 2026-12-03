package app.zevwine;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small helpers for the dark, large-text screen (built in code, no layout files). Same look as Water Goal, in wine and gold. */
final class Ui {
    private Ui() {}

    static final Typeface THIN = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface HEAVY = Typeface.create("sans-serif", Typeface.BOLD);

    static int dp(Context ctx, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics()));
    }

    /** Text size in pixels for {@code v} sp, so it follows the user's font size setting. */
    static float sp(Context ctx, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, ctx.getResources().getDisplayMetrics());
    }

    static int color(Context ctx, int res) {
        return ctx.getColor(res);
    }

    static TextView text(Context ctx, float sp, int colorRes) {
        TextView t = new TextView(ctx);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color(ctx, colorRes));
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    static GradientDrawable rounded(int fill, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(radiusPx);
        d.setColor(fill);
        return d;
    }

    static GradientDrawable oval(int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        return d;
    }

    /** Rounded background (fill may be transparent) that lightens while pressed. */
    static RippleDrawable pressable(int fill, float radiusPx) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), rounded(fill, radiusPx), rounded(0xFFFFFFFF, radiusPx));
    }

    /** Round background that lightens while pressed. */
    static RippleDrawable pressableOval(int fill) {
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), oval(fill), oval(0xFFFFFFFF));
    }

    /** A full-width text row inside a card, in gold, like a list action. */
    static Button rowButton(Context ctx, String label) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        b.setTextColor(color(ctx, R.color.accent));
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        b.setMinHeight(dp(ctx, 52));
        b.setMinimumHeight(dp(ctx, 52));
        b.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), null,
                rounded(0xFFFFFFFF, dp(ctx, 12))));
        return b;
    }

    /** A grouped, rounded dark-grey card. */
    static LinearLayout card(Context ctx) {
        LinearLayout l = column(ctx);
        l.setBackground(rounded(color(ctx, R.color.card), dp(ctx, 16)));
        l.setClipToOutline(true);
        return l;
    }

    /** Hairline between rows, inset from the start like a grouped list. */
    static View separator(Context ctx, LinearLayout parent, int insetDp) {
        View v = new View(ctx);
        v.setBackgroundColor(color(ctx, R.color.separator));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(ctx, 0.5f)));
        p.setMarginStart(dp(ctx, insetDp));
        parent.addView(v, p);
        return v;
    }

    /** Small grey title above a card. */
    static TextView sectionHeader(Context ctx, String label) {
        TextView t = text(ctx, 15, R.color.muted);
        t.setTypeface(MEDIUM);
        t.setText(label);
        t.setPaddingRelative(dp(ctx, 16), 0, dp(ctx, 16), 0);
        if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        return t;
    }

    static void setEnabled(View v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1f : 0.35f);
    }

    static LinearLayout column(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** A column that never grows wider than {@code maxDp} (tablets, landscape), centred by its parent. */
    static LinearLayout cappedColumn(Context ctx, int maxDp) {
        final int max = dp(ctx, maxDp);
        LinearLayout l = new LinearLayout(ctx) {
            @Override
            protected void onMeasure(int w, int h) {
                if (MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED && MeasureSpec.getSize(w) > max) {
                    w = MeasureSpec.makeMeasureSpec(max, MeasureSpec.EXACTLY);
                }
                super.onMeasure(w, h);
            }
        };
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static FrameLayout.LayoutParams centredTop() {
        return new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL);
    }

    static LinearLayout.LayoutParams matchWidth(Context ctx, int topMarginDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(ctx, topMarginDp);
        return p;
    }

    /**
     * Android 15+ always draws apps edge to edge; do the same from Android 11 and pad the
     * content so nothing sits under the status bar, navigation bar or camera cut-out.
     */
    static void edgeToEdge(Activity a, View root) {
        if (Build.VERSION.SDK_INT < 30) return;
        a.getWindow().setDecorFitsSystemWindows(false);
        final int l = root.getPaddingLeft(), t = root.getPaddingTop(), r = root.getPaddingRight(), b = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(l + i.left, t + i.top, r + i.right, b + i.bottom);
            return insets;
        });
    }
}
