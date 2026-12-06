package pl.cinekolor;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The simple screen: a row of looks with live thumbnails of YOUR picture,
 * one big STRENGTH slider, three easy knobs (warmth, brightness, grain),
 * AUTO balance, "colours from a film" and a PRO button for everything else.
 */
public class SimplePanel extends LinearLayout {

    public interface Host {
        void onGradeChanged();
        void onPickReference();
        void onOpenPro();
    }

    private static final int ORANGE = 0xFFFF8A3D, CARD = 0xFF24242C, TEAL = 0xFF1FB5B0;
    private static final int THUMB_W = 66, THUMB_H = 84;

    private final Grade grade;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService thumbWorker = Executors.newSingleThreadExecutor();

    /** -1 = "Z filmu" (colour match), otherwise a preset index */
    public int presetIndex = 0;
    private boolean userSetGrain;
    private int knob = 0;               // 0 warmth, 1 brightness, 2 grain

    private int[] srcPx;
    private int srcW, srcH;
    private float[] srcStats;
    private Bitmap refThumb;
    private int thumbGen;

    private final LinearLayout cards;
    private final ImageView[] thumbs = new ImageView[Presets.NAMES.length];
    private ImageView refView;
    private final TextView info;
    private final SeekBar strengthBar, knobBar;
    private final TextView strengthVal, knobVal;
    private final TextView[] knobBtns = new TextView[3];
    private final TextView autoBtn;

    public SimplePanel(Context c, Grade grade, Host host) {
        super(c);
        this.grade = grade;
        this.host = host;
        setOrientation(VERTICAL);
        setPadding(0, dp(6), 0, dp(4));

        info = text("", 12, 0xFFB0B0BA, false);
        info.setPadding(dp(14), 0, dp(14), dp(4));
        info.setMaxLines(2);
        addView(info);

        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        cards = new LinearLayout(c);
        cards.setPadding(dp(10), dp(2), dp(10), dp(2));
        hs.addView(cards);
        addView(hs);
        buildCards();

        // STRENGTH
        LinearLayout sRow = row();
        sRow.addView(text("SIŁA", 12, Color.WHITE, true), new LayoutParams(dp(62), -2));
        strengthBar = seek(100);
        sRow.addView(strengthBar, new LayoutParams(0, -2, 1));
        strengthVal = text("", 14, ORANGE, true);
        strengthVal.setGravity(Gravity.END);
        sRow.addView(strengthVal, new LayoutParams(dp(44), -2));
        addView(sRow);
        strengthBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                if (!u) return;
                grade.strength = p / 100f;
                strengthVal.setText(p + "%");
                host.onGradeChanged();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });

        // knob selector + one slider
        LinearLayout kRow = row();
        String[] kn = {"CIEPŁO", "JASNOŚĆ", "ZIARNO"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView b = text(kn[i], 11, Color.WHITE, true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(8), dp(6), dp(8), dp(6));
            b.setOnClickListener(v -> { knob = idx; refreshKnob(); });
            LayoutParams lp = new LayoutParams(-2, -2);
            lp.rightMargin = dp(6);
            kRow.addView(b, lp);
            knobBtns[i] = b;
        }
        addView(kRow);
        LinearLayout kRow2 = row();
        knobBar = seek(200);
        kRow2.addView(knobBar, new LayoutParams(0, -2, 1));
        knobVal = text("", 14, ORANGE, true);
        knobVal.setGravity(Gravity.END);
        kRow2.addView(knobVal, new LayoutParams(dp(44), -2));
        addView(kRow2);
        knobBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                if (!u) return;
                if (knob == 2) {
                    grade.grain = p / 200f;
                    userSetGrain = true;
                } else {
                    float v = (p - 100) / 100f;
                    if (Math.abs(v) < 0.04f) v = 0;
                    if (knob == 0) grade.userWarmth = v; else grade.userBrightness = v;
                }
                knobVal.setText(knobText());
                host.onGradeChanged();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });

        // AUTO + PRO
        LinearLayout bRow = row();
        autoBtn = text("", 12, Color.WHITE, true);
        autoBtn.setGravity(Gravity.CENTER);
        autoBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        autoBtn.setOnClickListener(v -> toggleAuto());
        bRow.addView(autoBtn);
        bRow.addView(new View(c), new LayoutParams(0, 1, 1));
        TextView pro = text("PRO ⚙", 12, Color.WHITE, true);
        pro.setGravity(Gravity.CENTER);
        pro.setPadding(dp(14), dp(8), dp(14), dp(8));
        pro.setBackground(rounded(0xFF3A3A44, 10));
        pro.setOnClickListener(v -> host.onOpenPro());
        bRow.addView(pro);
        addView(bRow);

        refreshAll();
    }

    // ------------------------------------------------------------------ small helpers

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable rounded(int color, float r) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(r));
        return d;
    }

    private TextView text(String s, float size, int color, boolean mono) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (mono) t.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        return t;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(getContext());
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(4), dp(10), dp(2));
        return r;
    }

    private SeekBar seek(int max) {
        SeekBar s = new SeekBar(getContext());
        s.setMax(max);
        s.setProgressTintList(ColorStateList.valueOf(ORANGE));
        s.setThumbTintList(ColorStateList.valueOf(ORANGE));
        return s;
    }

    private String knobText() {
        if (knob == 2) return Math.round(grade.grain * 100) + "";
        float v = knob == 0 ? grade.userWarmth : grade.userBrightness;
        int i = Math.round(v * 100);
        return i > 0 ? "+" + i : String.valueOf(i);
    }

    // ------------------------------------------------------------------ cards

    private View card(ImageView img, String name, int idx) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(3), dp(3), dp(3), dp(4));
        FrameLayout fr = new FrameLayout(getContext());
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackgroundColor(0xFF2A2A32);
        img.setClipToOutline(true);
        img.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(8));
            }
        });
        fr.addView(img, new FrameLayout.LayoutParams(dp(THUMB_W), dp(THUMB_H)));
        card.addView(fr);
        TextView t = text(name, 10, Color.WHITE, false);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(0, dp(3), 0, 0);
        card.addView(t, new LayoutParams(dp(THUMB_W + 6), -2));
        card.setOnClickListener(v -> {
            if (idx < 0) host.onPickReference();
            else selectPreset(idx);
        });
        card.setTag(idx);
        return card;
    }

    private void buildCards() {
        cards.removeAllViews();
        refView = new ImageView(getContext());
        View rc = card(refView, "＋ Z filmu", -1);
        cards.addView(rc);
        for (int i = 0; i < Presets.NAMES.length; i++) {
            thumbs[i] = new ImageView(getContext());
            GradientDrawable dd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, Presets.DOTS[i]);
            thumbs[i].setImageDrawable(dd);
            cards.addView(card(thumbs[i], Presets.NAMES[i], i));
        }
        if (refThumb != null) refView.setImageBitmap(refThumb);
        else {
            refView.setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[] {0xFF3A3A44, 0xFF1A1A1F}));
        }
    }

    private void highlightCards() {
        for (int i = 0; i < cards.getChildCount(); i++) {
            View v = cards.getChildAt(i);
            int idx = (Integer) v.getTag();
            boolean sel = idx == presetIndex;
            GradientDrawable bg = rounded(sel ? 0x33FF8A3D : 0x00000000, 10);
            if (sel) bg.setStroke(dp(2), ORANGE);
            v.setBackground(bg);
        }
    }

    public void selectPreset(int i) {
        presetIndex = i;
        Presets.apply(i, grade);
        if (!userSetGrain) grade.grain = Presets.suggestedGrain(i);
        refreshAll();
        host.onGradeChanged();
    }

    private void toggleAuto() {
        if (!grade.autoBalance && srcStats == null) {
            android.widget.Toast.makeText(getContext(), "Chwilka – czekam na obraz…",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        grade.autoBalance = !grade.autoBalance;
        if (grade.autoBalance) grade.setAutoBalanceFrom(srcStats);
        refreshAll();
        refreshThumbs();
        host.onGradeChanged();
    }

    /** Re-measures AUTO balance on the current picture (e.g. after the camera moved). */
    public void remeasureAuto() {
        if (grade.autoBalance && srcStats != null) {
            grade.setAutoBalanceFrom(srcStats);
            host.onGradeChanged();
        }
    }

    private void refreshKnob() {
        for (int i = 0; i < 3; i++) {
            knobBtns[i].setBackground(rounded(i == knob ? TEAL : CARD, 10));
        }
        if (knob == 2) {
            knobBar.setMax(200);
            knobBar.setProgress(Math.round(grade.grain * 200));
        } else {
            float v = knob == 0 ? grade.userWarmth : grade.userBrightness;
            knobBar.setProgress(Math.round(v * 100 + 100));
        }
        knobVal.setText(knobText());
    }

    public void refreshAll() {
        highlightCards();
        info.setText(presetIndex < 0
                ? "Kolory z filmu – Twój obraz dostał paletę i kontrast z wybranego kadru."
                : Presets.INFO[presetIndex]);
        strengthBar.setProgress(Math.round(grade.strength * 100));
        strengthVal.setText(Math.round(grade.strength * 100) + "%");
        autoBtn.setText(grade.autoBalance ? "AUTO ✓" : "AUTO");
        autoBtn.setTextColor(grade.autoBalance ? Color.BLACK : Color.WHITE);
        autoBtn.setBackground(rounded(grade.autoBalance ? ORANGE : 0xFF3A3A44, 10));
        refreshKnob();
    }

    // ------------------------------------------------------------------ pictures

    /** The current picture (small), used for thumbnails, AUTO and colour match. */
    public void setSource(int[] px, int w, int h) {
        srcPx = px;
        srcW = w;
        srcH = h;
        srcStats = Grade.labStats(px);
        refreshThumbs();
    }

    public boolean hasSource() { return srcPx != null; }

    /** A film still chosen by the user. */
    public void setReference(int[] refPx, Bitmap thumb) {
        if (srcStats == null) {
            android.widget.Toast.makeText(getContext(), "Chwilka – czekam na obraz…",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        refThumb = thumb;
        refView.setImageBitmap(thumb);
        presetIndex = -1;
        grade.resetLook();
        grade.matchRef = Grade.labStats(refPx);
        grade.matchSrc = srcStats.clone();
        grade.matchAmount = 1f;
        grade.film = 0.6f;
        grade.skinProtect = 0.6f;
        if (!userSetGrain) grade.grain = 0.2f;
        refreshAll();
        host.onGradeChanged();
    }

    private void refreshThumbs() {
        final int[] px = srcPx;
        if (px == null) return;
        final int w = srcW, h = srcH;
        final int gen = ++thumbGen;
        final boolean auto = grade.autoBalance;
        final float bl = grade.balL, ba = grade.balA, bb = grade.balB;
        thumbWorker.execute(() -> {
            for (int i = 0; i < Presets.NAMES.length; i++) {
                if (gen != thumbGen) return;
                Grade g = new Grade();
                Presets.apply(i, g);
                g.autoBalance = auto; g.balL = bl; g.balA = ba; g.balB = bb;
                float[] lut = g.buildLut(17);
                int[] d = new int[px.length];
                Grade.applyLut(px, d, lut, 17);
                Bitmap bm = Bitmap.createBitmap(d, w, h, Bitmap.Config.ARGB_8888);
                final int idx = i;
                main.post(() -> { if (gen == thumbGen) thumbs[idx].setImageBitmap(bm); });
            }
        });
    }

    /** Small ARGB copy of a picture (max side ~maxSide) for thumbnails and statistics. */
    public static int[] shrink(int[] px, int w, int h, int maxSide, int[] outWH) {
        int step = Math.max(1, Math.max(w, h) / maxSide);
        int sw = w / step, sh = h / step;
        int[] o = new int[sw * sh];
        for (int y = 0; y < sh; y++)
            for (int x = 0; x < sw; x++) o[y * sw + x] = px[(y * step) * w + x * step];
        outWH[0] = sw;
        outWH[1] = sh;
        return o;
    }

    public void release() { thumbWorker.shutdownNow(); }
}
