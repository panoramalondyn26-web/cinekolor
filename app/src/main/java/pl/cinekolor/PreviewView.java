package pl.cinekolor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.widget.ImageView;

import java.util.List;

/** Shows the graded picture; tapping it picks a colour. Draws the picked spots. */
public class PreviewView extends ImageView {

    public interface TapListener { void onTap(float nx, float ny); }

    private final Paint ringOuter = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringInner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<Grade.Pick> picks;
    private int selected = -1;
    private boolean showPicks;
    private TapListener tapListener;
    private float downX, downY;

    public PreviewView(Context c) {
        super(c);
        setScaleType(ScaleType.FIT_CENTER);
        ringOuter.setStyle(Paint.Style.STROKE);
        ringOuter.setColor(Color.BLACK);
        ringOuter.setStrokeWidth(dp(4));
        ringInner.setStyle(Paint.Style.STROKE);
        ringInner.setColor(Color.WHITE);
        ringInner.setStrokeWidth(dp(2));
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    public void setTapListener(TapListener l) { tapListener = l; }

    public void setPicks(List<Grade.Pick> picks, int selected, boolean show) {
        this.picks = picks;
        this.selected = selected;
        this.showPicks = show;
        invalidate();
    }

    /** View point -> picture point (0..1), or null if outside the picture. */
    private float[] toImage(float x, float y) {
        Drawable d = getDrawable();
        if (d == null) return null;
        Matrix inv = new Matrix();
        if (!getImageMatrix().invert(inv)) return null;
        float[] p = {x - getPaddingLeft(), y - getPaddingTop()};
        inv.mapPoints(p);
        float nx = p[0] / d.getIntrinsicWidth(), ny = p[1] / d.getIntrinsicHeight();
        if (nx < 0 || ny < 0 || nx > 1 || ny > 1) return null;
        return new float[] {nx, ny};
    }

    private float[] toView(float nx, float ny) {
        Drawable d = getDrawable();
        if (d == null) return null;
        float[] p = {nx * d.getIntrinsicWidth(), ny * d.getIntrinsicHeight()};
        getImageMatrix().mapPoints(p);
        p[0] += getPaddingLeft();
        p[1] += getPaddingTop();
        return p;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            if (Math.hypot(e.getX() - downX, e.getY() - downY) < dp(20)) {
                float[] n = toImage(e.getX(), e.getY());
                if (n != null && tapListener != null) tapListener.onTap(n[0], n[1]);
            }
            return true;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (!showPicks || picks == null) return;
        for (int i = 0; i < picks.size(); i++) {
            Grade.Pick p = picks.get(i);
            float[] v = toView(p.nx, p.ny);
            if (v == null) continue;
            float r = i == selected ? dp(16) : dp(11);
            fill.setColor(p.color | 0xFF000000);
            c.drawCircle(v[0], v[1], r - dp(2), fill);
            c.drawCircle(v[0], v[1], r, ringOuter);
            c.drawCircle(v[0], v[1], r, ringInner);
        }
    }
}
