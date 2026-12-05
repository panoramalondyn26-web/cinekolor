package pl.cinekolor;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Tabs + controls for a Grade (used by the live camera). */
public class GradePanel extends LinearLayout {

    public interface Listener { void onGradeChanged(); }

    public static final int ORANGE = 0xFFFF8A3D, TEAL = 0xFF1FB5B0, CARD = 0xFF24242C;
    public static final int TAB_STYLE = 0, TAB_LIGHT = 1, TAB_COLOR = 2, TAB_WHEEL = 3, TAB_PICK = 4, TAB_FX = 5;
    private static final String[] TAB_NAMES = {"Style", "Światło", "Kolor", "Koło", "Wybierz kolor", "Efekty"};

    private final Grade grade;
    private final Listener listener;
    private final LinearLayout panel;
    private View tabBar;
    private final List<Button> tabButtons = new ArrayList<>();
    public int presetIndex = 0;
    private int wheelIndex = 1;
    private int selectedPick = -1;
    private int tab = TAB_STYLE;

    interface Getter { float get(); }
    interface Setter { void set(float v); }

    public GradePanel(Context c, Grade grade, Listener listener) {
        super(c);
        this.grade = grade;
        this.listener = listener;
        setOrientation(VERTICAL);

        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(c);
        tabs.setPadding(dp(8), dp(6), dp(8), dp(2));
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int idx = i;
            Button t = button(TAB_NAMES[i], CARD);
            t.setOnClickListener(v -> showTab(idx));
            LayoutParams lp = new LayoutParams(-2, -2);
            lp.rightMargin = dp(6);
            tabs.addView(t, lp);
            tabButtons.add(t);
        }
        hs.addView(tabs);
        tabBar = hs;
        addView(hs);

        ScrollView sv = new ScrollView(c);
        panel = new LinearLayout(c);
        panel.setOrientation(VERTICAL);
        panel.setPadding(dp(16), dp(4), dp(16), dp(8));
        sv.addView(panel);
        addView(sv, new LayoutParams(-1, dp(230)));
        showTab(TAB_STYLE);
    }

    public int getTab() { return tab; }

    public void setTabsVisible(boolean v) { tabBar.setVisibility(v ? VISIBLE : GONE); }

    /** Rebuilds the current tab (e.g. after a value changed elsewhere). */
    public void refresh() { showTab(tab); }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable rounded(int color, float r) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(r));
        return d;
    }

    private Button button(String text, int color) {
        Button b = new Button(getContext());
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(Color.WHITE);
        b.setBackground(rounded(color, 12));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        return b;
    }

    private void changed() { listener.onGradeChanged(); }

    /** Called when the user tapped the live picture and a colour was read. */
    public void addPick(int rgb, float nx, float ny) {
        float[] hsv = new float[3];
        Color.RGBToHSV(Color.red(rgb), Color.green(rgb), Color.blue(rgb), hsv);
        if (hsv[1] < 0.08f || hsv[2] < 0.05f) {
            android.widget.Toast.makeText(getContext(),
                    "To miejsce jest prawie szare lub czarne. Stuknij w coś bardziej kolorowego.",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        // tapping the same colour again selects it instead of adding a duplicate
        for (int i = 0; i < grade.picks.size(); i++) {
            float d = Math.abs(grade.picks.get(i).hue - hsv[0]);
            if (d > 180) d = 360 - d;
            if (d < 12) { selectedPick = i; showTab(TAB_PICK); return; }
        }
        if (grade.picks.size() >= 6) {
            android.widget.Toast.makeText(getContext(), "Maksymalnie 6 kolorów. Usuń któryś.",
                    android.widget.Toast.LENGTH_SHORT).show();
            showTab(TAB_PICK);
            return;
        }
        Grade.Pick p = new Grade.Pick();
        p.hue = hsv[0];
        p.nx = nx;
        p.ny = ny;
        p.color = rgb | 0xFF000000;
        grade.picks.add(p);
        selectedPick = grade.picks.size() - 1;
        showTab(TAB_PICK);
    }

    public void showTab(int t) {
        tab = t;
        for (int i = 0; i < tabButtons.size(); i++) tabButtons.get(i).setBackground(rounded(i == t ? ORANGE : CARD, 12));
        panel.removeAllViews();
        switch (t) {
            case TAB_STYLE: buildStyle(); break;
            case TAB_LIGHT:
                slider("Ekspozycja", -1, 1, 0, () -> grade.exposure, v -> grade.exposure = v);
                slider("Kontrast", -1, 1, 0, () -> grade.contrast, v -> grade.contrast = v);
                slider("Cienie", -1, 1, 0, () -> grade.shadows, v -> grade.shadows = v);
                slider("Światła", -1, 1, 0, () -> grade.highlights, v -> grade.highlights = v);
                break;
            case TAB_COLOR:
                slider("Temperatura (zimno ↔ ciepło)", -1, 1, 0, () -> grade.temperature, v -> grade.temperature = v);
                slider("Odcień (zieleń ↔ róż)", -1, 1, 0, () -> grade.tint, v -> grade.tint = v);
                slider("Nasycenie", -1, 1, 0, () -> grade.saturation, v -> grade.saturation = v);
                break;
            case TAB_WHEEL: buildWheel(); break;
            case TAB_PICK: buildPick(); break;
            case TAB_FX:
                hint("Halacja: czerwono-pomarańczowa poświata wokół jasnych miejsc, jak na kliszy.");
                slider("Halacja – siła", 0, 1, 0, () -> grade.halation, v -> grade.halation = v);
                slider("Halacja – rozmiar", 0, 1, 0.5f, () -> grade.halationSize, v -> grade.halationSize = v);
                break;
            default: break;
        }
    }

    private void hint(String s) {
        TextView tv = new TextView(getContext());
        tv.setText(s);
        tv.setTextColor(0xFFB0B0BA);
        tv.setTextSize(13);
        tv.setPadding(0, dp(4), 0, dp(6));
        panel.addView(tv);
    }

    private void slider(String label, float min, float max, float def, Getter get, Setter set) {
        LinearLayout head = new LinearLayout(getContext());
        head.setPadding(0, dp(4), 0, 0);
        TextView name = new TextView(getContext());
        name.setText(label);
        name.setTextColor(Color.WHITE);
        name.setTextSize(14);
        head.addView(name, new LayoutParams(0, -2, 1));
        TextView val = new TextView(getContext());
        val.setTextColor(ORANGE);
        val.setTextSize(14);
        head.addView(val);
        panel.addView(head);
        SeekBar sb = new SeekBar(getContext());
        sb.setMax(200);
        sb.setProgressTintList(ColorStateList.valueOf(ORANGE));
        sb.setThumbTintList(ColorStateList.valueOf(ORANGE));
        sb.setProgress(Math.round((get.get() - min) / (max - min) * 200));
        val.setText(fmt(get.get(), min));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                float v = min + (max - min) * p / 200f;
                if (Math.abs(v - def) < 0.025f * (max - min)) v = def;
                set.set(v);
                val.setText(fmt(v, min));
                changed();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        head.setOnClickListener(v -> {
            set.set(def);
            sb.setProgress(Math.round((def - min) / (max - min) * 200));
            val.setText(fmt(def, min));
            changed();
        });
        panel.addView(sb);
    }

    private static String fmt(float v, float min) {
        int i = Math.round(v * 100);
        return (min < 0 && i > 0) ? "+" + i : String.valueOf(i);
    }

    private void buildStyle() {
        HorizontalScrollView hs = new HorizontalScrollView(getContext());
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(getContext());
        for (int i = 0; i < Presets.NAMES.length; i++) {
            final int idx = i;
            LinearLayout card = new LinearLayout(getContext());
            card.setOrientation(VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(8), dp(8), dp(8), dp(8));
            GradientDrawable bg = rounded(CARD, 14);
            if (i == presetIndex) bg.setStroke(dp(2), ORANGE);
            card.setBackground(bg);
            View dot = new View(getContext());
            GradientDrawable dd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, Presets.DOTS[i]);
            dd.setShape(GradientDrawable.OVAL);
            dot.setBackground(dd);
            card.addView(dot, new LayoutParams(dp(40), dp(40)));
            TextView tv = new TextView(getContext());
            tv.setText(Presets.NAMES[i]);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(12);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, dp(4), 0, 0);
            card.addView(tv, new LayoutParams(dp(74), -2));
            card.setOnClickListener(v -> {
                presetIndex = idx;
                Presets.apply(idx, grade);
                showTab(TAB_STYLE);
                changed();
            });
            LayoutParams lp = new LayoutParams(-2, -2);
            lp.rightMargin = dp(8);
            row.addView(card, lp);
        }
        hs.addView(row);
        panel.addView(hs);
        hint(Presets.INFO[presetIndex] + "\nPotem dopracuj w innych zakładkach i naciśnij 🔒, żeby zablokować.");
    }

    private void buildWheel() {
        LinearLayout seg = new LinearLayout(getContext());
        String[] names = {"Cienie", "Środek", "Światła"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button b = button(names[i], i == wheelIndex ? TEAL : CARD);
            b.setOnClickListener(v -> { wheelIndex = idx; showTab(TAB_WHEEL); });
            LayoutParams lp = new LayoutParams(0, -2, 1);
            lp.rightMargin = dp(6);
            seg.addView(b, lp);
        }
        panel.addView(seg);
        ColorWheelView wheel = new ColorWheelView(getContext());
        wheel.setValue(grade.wheelHue[wheelIndex], grade.wheelAmt[wheelIndex]);
        wheel.setListener((h, a) -> {
            grade.wheelHue[wheelIndex] = h;
            grade.wheelAmt[wheelIndex] = a;
            changed();
        });
        LayoutParams wlp = new LayoutParams(-1, dp(170));
        wlp.topMargin = dp(4);
        panel.addView(wheel, wlp);
        Button reset = button("Wyzeruj to koło", 0xFF3A3A44);
        reset.setOnClickListener(v -> {
            grade.wheelAmt[wheelIndex] = 0;
            showTab(TAB_WHEEL);
            changed();
        });
        LayoutParams rlp = new LayoutParams(-2, -2);
        rlp.gravity = Gravity.CENTER_HORIZONTAL;
        panel.addView(reset, rlp);
    }

    private void buildPick() {
        if (grade.picks.isEmpty()) {
            TextView big = new TextView(getContext());
            big.setText("👆 Stuknij palcem w obraz kamery,\nw kolor który chcesz zmienić");
            big.setTextColor(Color.WHITE);
            big.setTextSize(17);
            big.setGravity(Gravity.CENTER);
            big.setPadding(0, dp(20), 0, dp(8));
            panel.addView(big);
            hint("Np. niebo → bardziej turkusowe, trawa → złota, skóra → cieplejsza. Zmienia się tylko ten kolor.");
            return;
        }
        if (selectedPick < 0 || selectedPick >= grade.picks.size()) selectedPick = grade.picks.size() - 1;
        hint("Twoje kolory (stuknij w obraz, żeby dodać kolejny):");
        LinearLayout chips = new LinearLayout(getContext());
        for (int i = 0; i < grade.picks.size(); i++) {
            final int idx = i;
            View chip = new View(getContext());
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(grade.picks.get(i).color);
            d.setStroke(dp(i == selectedPick ? 3 : 1), i == selectedPick ? Color.WHITE : 0xFF555555);
            chip.setBackground(d);
            chip.setOnClickListener(v -> { selectedPick = idx; showTab(TAB_PICK); });
            LayoutParams lp = new LayoutParams(dp(34), dp(34));
            lp.rightMargin = dp(10);
            chips.addView(chip, lp);
        }
        panel.addView(chips);
        final Grade.Pick p = grade.picks.get(selectedPick);
        slider("Zmień kolor (odcień)", -1, 1, 0, () -> p.dHue, v -> p.dHue = v);
        slider("Nasycenie tego koloru", -1, 1, 0, () -> p.dSat, v -> p.dSat = v);
        slider("Jasność tego koloru", -1, 1, 0, () -> p.dLum, v -> p.dLum = v);
        Button rm = button("Usuń ten kolor", 0xFF3A3A44);
        rm.setOnClickListener(v -> {
            grade.picks.remove(p);
            selectedPick = grade.picks.size() - 1;
            showTab(TAB_PICK);
            changed();
        });
        LayoutParams lp = new LayoutParams(-2, -2);
        lp.topMargin = dp(6);
        panel.addView(rm, lp);
    }

    @SuppressWarnings("unused")
    private static Typeface bold() { return Typeface.DEFAULT_BOLD; }
}
