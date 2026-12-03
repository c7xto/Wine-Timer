package app.zevwine;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.CompoundButton;
import android.widget.Switch;

/**
 * A round-ended on/off switch with a sliding white knob (gold when on). It is a normal
 * CompoundButton, so it keeps the checked-change listener, focus and screen-reader support.
 * The touch area (64 x 48 dp) is larger than the drawing (51 x 31 dp).
 */
final class PillSwitch extends CompoundButton {
    private static final float TRACK_W = 51, TRACK_H = 31, KNOB_INSET = 2;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private final int onColor, offColor;
    private float pos; // 0 = off, 1 = on; animated between
    private ValueAnimator anim;

    PillSwitch(Context ctx) {
        super(ctx);
        onColor = Ui.color(ctx, R.color.accent);
        offColor = Ui.color(ctx, R.color.switch_off);
        setBackground(null);
        setButtonDrawable(null);
        setClickable(true);
        setFocusable(true);
        setText("");
        pos = isChecked() ? 1 : 0;
    }

    @Override
    public void setChecked(boolean checked) {
        boolean changed = checked != isChecked();
        super.setChecked(checked); // may run during the super constructor, before fields exist
        if (!changed) return;
        float target = checked ? 1 : 0;
        if (anim != null) anim.cancel();
        if (isLaidOut() && isShown()) {
            anim = ValueAnimator.ofFloat(pos, target);
            anim.setDuration(220);
            anim.addUpdateListener(a -> {
                pos = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        } else {
            pos = target;
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(Ui.dp(getContext(), 64), w), resolveSize(Ui.dp(getContext(), 48), h));
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float tw = TRACK_W * d, th = TRACK_H * d;
        float left = (getWidth() - tw) / 2f;
        float top = (getHeight() - th) / 2f;
        track.set(left, top, left + tw, top + th);

        paint.setShadowLayer(0, 0, 0, 0);
        paint.setColor(blend(offColor, onColor, pos));
        c.drawRoundRect(track, th / 2f, th / 2f, paint);

        float r = th / 2f - KNOB_INSET * d;
        float cx = track.left + th / 2f + pos * (tw - th);
        paint.setColor(0xFFFFFFFF);
        paint.setShadowLayer(2.5f * d, 0, 1.5f * d, 0x55000000);
        c.drawCircle(cx, track.centerY(), r, paint);
    }

    private static int blend(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8)
                | Math.round(ab + (bb - ab) * t);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return Switch.class.getName();
    }
}
