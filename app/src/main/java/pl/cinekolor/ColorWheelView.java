package pl.cinekolor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.MotionEvent;
import android.view.View;

/** Round colour wheel with one dot you drag with a finger. Centre = no change. */
public class ColorWheelView extends View {

    public interface Listener { void onChange(float hue, float amount); }

    private final Paint wheel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float hue, amount;
    private Listener listener;
    private float cx, cy, radius;

    public ColorWheelView(Context c) {
        super(c);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(0x66FFFFFF);
        ring.setStrokeWidth(dp(1.5f));
        dot.setStyle(Paint.Style.STROKE);
        dot.setStrokeWidth(dp(3));
        dot.setColor(Color.WHITE);
        cross.setColor(0x88FFFFFF);
        cross.setStrokeWidth(dp(1));
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    public void setListener(Listener l) { listener = l; }

    public void setValue(float hue, float amount) {
        this.hue = hue;
        this.amount = amount;
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int size = MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(hSpec) : Math.min(w, (int) dp(230));
        setMeasuredDimension(w, size);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        cx = w / 2f;
        cy = h / 2f;
        radius = Math.min(w, h) / 2f - dp(10);
        int[] colors = new int[13];
        for (int i = 0; i <= 12; i++) colors[i] = Color.HSVToColor(new float[] {i * 30f % 360f, 0.85f, 0.9f});
        wheel.setShader(new SweepGradient(cx, cy, colors, null));
        fade.setShader(new RadialGradient(cx, cy, radius,
                new int[] {0xFF7A7A7A, 0x007A7A7A}, new float[] {0f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawCircle(cx, cy, radius, wheel);
        c.drawCircle(cx, cy, radius, fade);
        c.drawCircle(cx, cy, radius, ring);
        c.drawLine(cx - dp(8), cy, cx + dp(8), cy, cross);
        c.drawLine(cx, cy - dp(8), cx, cy + dp(8), cross);
        double a = Math.toRadians(hue);
        float px = cx + (float) Math.cos(a) * amount * radius;
        float py = cy + (float) Math.sin(a) * amount * radius;
        c.drawCircle(px, py, dp(11), dot);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                // fall through
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - cx, dy = e.getY() - cy;
                float d = (float) Math.sqrt(dx * dx + dy * dy) / radius;
                amount = Math.min(1f, d);
                if (amount < 0.04f) amount = 0;          // snap to centre
                float h = (float) Math.toDegrees(Math.atan2(dy, dx));
                if (h < 0) h += 360f;
                hue = h;
                invalidate();
                if (listener != null) listener.onChange(hue, amount);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default:
                return true;
        }
    }
}
