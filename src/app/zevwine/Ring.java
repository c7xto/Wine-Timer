package app.zevwine;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Today's progress as a thick round-capped ring, wine red to gold on a dark track; animates when it changes. */
final class Ring extends View {
    private static final float STROKE_DP = 18;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final int light, deep;
    private float shown;          // 0..1 as drawn
    private ValueAnimator anim;

    Ring(Context ctx) {
        super(ctx);
        float w = Ui.dp(ctx, STROKE_DP);
        for (Paint p : new Paint[] {track, arc}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(w);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        track.setColor(Ui.color(ctx, R.color.track));
        light = Ui.color(ctx, R.color.accent_light);
        deep = Ui.color(ctx, R.color.accent_deep);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // the text in the middle says it
    }

    /** Progress 0..1 (more than 1 is drawn as a full ring). */
    void setProgress(float target, boolean animate) {
        target = Math.max(0, Math.min(1, target));
        if (anim != null) anim.cancel();
        if (!animate || !isLaidOut() || Math.abs(target - shown) < 0.001f) {
            shown = target;
            invalidate();
            return;
        }
        anim = ValueAnimator.ofFloat(shown, target);
        anim.setDuration(520);
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(a -> {
            shown = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float half = track.getStrokeWidth() / 2f;
        float size = Math.min(w, h);
        float left = (w - size) / 2f, top = (h - size) / 2f;
        box.set(left + half, top + half, left + size - half, top + size - half);
        SweepGradient g = new SweepGradient(box.centerX(), box.centerY(), new int[] {deep, light, deep}, null);
        Matrix m = new Matrix();
        m.setRotate(-90, box.centerX(), box.centerY()); // gradient starts at the top, like the arc
        g.setLocalMatrix(m);
        arc.setShader(g);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawArc(box, 0, 360, false, track);
        if (shown <= 0) return;
        if (shown >= 0.999f) c.drawArc(box, 0, 360, false, arc);
        else c.drawArc(box, -90, Math.max(1f, shown * 360), false, arc);
    }
}
