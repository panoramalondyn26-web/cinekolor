package pl.cinekolor;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.SingleColorLut;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import androidx.media3.ui.PlayerView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@UnstableApi
public class EditorActivity extends Activity {

    private static final int ORANGE = 0xFFFF8A3D;
    private static final int TEAL = 0xFF1FB5B0;
    private static final int BG = 0xFF101014;
    private static final int CARD = 0xFF1C1C22;
    private static final int REQ_LUT = 10;
    private static final int LUT_N = 33;
    private static final int PREVIEW_MAX = 1280;

    private static final int TAB_STYLE = 0, TAB_LIGHT = 1, TAB_COLOR = 2, TAB_WHEEL = 3, TAB_PICK = 4, TAB_FX = 5, TAB_SIMPLE = 6;
    private static final String[] TAB_NAMES = {"PRO: Style", "Światło", "Kolor", "Koło", "Wybierz kolor", "Efekty", "★ Prosty"};
    private static final int[] TAB_ORDER = {TAB_SIMPLE, TAB_STYLE, TAB_LIGHT, TAB_COLOR, TAB_WHEEL, TAB_PICK, TAB_FX};
    private static final int REQ_REF = 11;
    private SimplePanel simplePanel;

    private Uri uri;
    private boolean video;
    private Grade grade = new Grade();
    private int presetIndex = 0;
    private int wheelIndex = 1;
    private int selectedPick = -1;
    private int tab = TAB_STYLE;

    private Bitmap original, shown;
    private int[] srcPixels;
    private int pw, ph;
    private boolean rendering, dirty, showOriginal;

    private PreviewView preview;
    private PlayerView playerView;
    private ExoPlayer player;
    private Button playBtn;
    private TextView busy;
    private LinearLayout panel;
    private final List<Button> tabButtons = new ArrayList<>();

    private MediaMetadataRetriever retriever;
    private long durationUs, frameUs;
    private Transformer transformer;
    private boolean saving;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    interface Getter { float get(); }
    interface Setter { void set(float v); }

    // ------------------------------------------------------------------ setup

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        uri = getIntent().getData();
        video = getIntent().getBooleanExtra("video", false);
        java.io.Serializable sg = getIntent().getSerializableExtra("grade");
        if (sg instanceof Grade) grade = (Grade) sg;
        presetIndex = getIntent().getIntExtra("preset", 0);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        buildUi();
        simplePanel = new SimplePanel(this, grade, new SimplePanel.Host() {
            @Override public void onGradeChanged() { requestRender(); }
            @Override public void onPickReference() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                startActivityForResult(i, REQ_REF);
            }
            @Override public void onOpenPro() { showTab(TAB_STYLE); }
        });
        simplePanel.presetIndex = sg instanceof Grade ? presetIndex : 0;
        if (!(sg instanceof Grade)) simplePanel.selectPreset(1);
        showTab(TAB_SIMPLE);
        load();
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private Button smallButton(String text, int color) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextSize(14);
        btn.setTextColor(Color.WHITE);
        btn.setBackground(rounded(color, 12));
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        btn.setPadding(dp(14), dp(8), dp(14), dp(8));
        return btn;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        // top bar
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(10), dp(8), dp(10), dp(8));
        Button back = smallButton("✕", 0xFF2A2A32);
        back.setOnClickListener(v -> finish());
        top.addView(back);
        View space = new View(this);
        top.addView(space, new LinearLayout.LayoutParams(0, 1, 1));
        Button before = smallButton("Przed / Po", 0xFF2A2A32);
        before.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                showOriginal = true;
                if (original != null) preview.setImageBitmap(original);
                before.setText("Oryginał");
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                showOriginal = false;
                if (shown != null) preview.setImageBitmap(shown);
                before.setText("Przed / Po");
            }
            return true;
        });
        top.addView(before);
        Button save = smallButton("Zapisz", ORANGE);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2);
        slp.leftMargin = dp(8);
        save.setOnClickListener(v -> save());
        top.addView(save, slp);
        root.addView(top);

        // preview
        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        preview = new PreviewView(this);
        preview.setTapListener(this::onTap);
        stage.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        if (video) {
            playerView = new PlayerView(this);
            playerView.setUseController(false);
            playerView.setVisibility(View.GONE);
            stage.addView(playerView, new FrameLayout.LayoutParams(-1, -1));
        }
        busy = new TextView(this);
        busy.setTextColor(Color.WHITE);
        busy.setTextSize(16);
        busy.setGravity(Gravity.CENTER);
        busy.setBackground(rounded(0xCC000000, 14));
        busy.setPadding(dp(20), dp(14), dp(20), dp(14));
        busy.setText("Wczytywanie…");
        stage.addView(busy, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));

        // video controls
        if (video) {
            LinearLayout vrow = new LinearLayout(this);
            vrow.setGravity(Gravity.CENTER_VERTICAL);
            vrow.setPadding(dp(10), dp(4), dp(10), 0);
            playBtn = smallButton("▶", 0xFF2A2A32);
            playBtn.setOnClickListener(v -> togglePlay());
            vrow.addView(playBtn);
            SeekBar seek = new SeekBar(this);
            seek.setMax(1000);
            tint(seek, TEAL);
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int p, boolean u) {}
                @Override public void onStartTrackingTouch(SeekBar s) { stopPlayback(); }
                @Override public void onStopTrackingTouch(SeekBar s) {
                    frameUs = durationUs * s.getProgress() / 1000L;
                    loadVideoFrame(frameUs);
                }
            });
            vrow.addView(seek, new LinearLayout.LayoutParams(0, -2, 1));
            root.addView(vrow);
        }

        // tabs
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(dp(8), dp(8), dp(8), dp(4));
        for (int i : TAB_ORDER) {
            final int idx = i;
            Button t = smallButton(TAB_NAMES[i], CARD);
            t.setTag(i);
            t.setOnClickListener(v -> showTab(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(6);
            tabs.addView(t, lp);
            tabButtons.add(t);
        }
        hs.addView(tabs);
        root.addView(hs);

        // panel
        ScrollView sv = new ScrollView(this);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(6), dp(16), dp(16));
        sv.addView(panel);
        root.addView(sv, new LinearLayout.LayoutParams(-1, dp(290)));

        setContentView(root);
    }

    private void tint(SeekBar s, int color) {
        s.setProgressTintList(ColorStateList.valueOf(color));
        s.setThumbTintList(ColorStateList.valueOf(color));
    }

    // ------------------------------------------------------------------ loading

    private void load() {
        worker.execute(() -> {
            try {
                Bitmap bm;
                if (video) {
                    retriever = new MediaMetadataRetriever();
                    retriever.setDataSource(this, uri);
                    String d = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                    durationUs = d == null ? 0 : Long.parseLong(d) * 1000L;
                    frameUs = Math.min(durationUs / 3, 1_000_000L);
                    bm = grabFrame(frameUs);
                } else {
                    bm = decodePhoto(PREVIEW_MAX);
                }
                if (bm == null) throw new Exception("pusty obraz");
                final Bitmap fb = bm;
                main.post(() -> setSource(fb));
            } catch (Exception e) {
                main.post(() -> {
                    toast("Nie można otworzyć pliku: " + e.getMessage());
                    finish();
                });
            }
        });
    }

    private Bitmap grabFrame(long us) {
        Bitmap bm = retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST);
        if (bm == null) bm = retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        if (bm == null) return null;
        // make sure the frame is upright and keeps its real proportions
        int rot = 0;
        try {
            String r = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            if (r != null) rot = Integer.parseInt(r);
        } catch (Exception ignored) {}
        String vw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
        String vh = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
        if (vw != null && vh != null) {
            int w = Integer.parseInt(vw), h = Integer.parseInt(vh);
            boolean side = rot == 90 || rot == 270;
            int uw = side ? h : w, uh = side ? w : h;           // upright size
            boolean frameLandscape = bm.getWidth() >= bm.getHeight();
            boolean shouldLandscape = uw >= uh;
            if (frameLandscape != shouldLandscape && rot != 0) {
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.postRotate(rot);
                Bitmap r2 = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
                if (r2 != bm) bm.recycle();
                bm = r2;
            }
        }
        int m = Math.max(bm.getWidth(), bm.getHeight());
        if (m > PREVIEW_MAX) {
            float k = PREVIEW_MAX / (float) m;
            Bitmap s2 = Bitmap.createScaledBitmap(bm, Math.round(bm.getWidth() * k), Math.round(bm.getHeight() * k), true);
            if (s2 != bm) bm.recycle();
            bm = s2;
        }
        return toArgb(bm);
    }

    private void loadVideoFrame(long us) {
        busy.setText("Wczytywanie klatki…");
        busy.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            Bitmap bm = null;
            try { bm = grabFrame(us); } catch (Exception ignored) {}
            final Bitmap fb = bm;
            main.post(() -> {
                if (fb != null) setSource(fb);
                else busy.setVisibility(View.GONE);
            });
        });
    }

    private Bitmap decodePhoto(int maxSide) throws Exception {
        ImageDecoder.Source src = ImageDecoder.createSource(getContentResolver(), uri);
        Bitmap bm = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setMutableRequired(true);
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            int m = Math.max(w, h);
            if (m > maxSide) {
                float k = maxSide / (float) m;
                decoder.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
            }
        });
        return toArgb(bm);
    }

    private static Bitmap toArgb(Bitmap bm) {
        if (bm == null) return null;
        if (bm.getConfig() != Bitmap.Config.ARGB_8888) {
            Bitmap c = bm.copy(Bitmap.Config.ARGB_8888, true);
            bm.recycle();
            return c;
        }
        return bm;
    }

    private void setSource(Bitmap bm) {
        original = bm;
        pw = bm.getWidth();
        ph = bm.getHeight();
        srcPixels = new int[pw * ph];
        bm.getPixels(srcPixels, 0, pw, 0, 0, pw, ph);
        int[] wh = new int[2];
        int[] small = SimplePanel.shrink(srcPixels, pw, ph, 200, wh);
        simplePanel.setSource(small, wh[0], wh[1]);
        if (shown == null) preview.setImageBitmap(bm);
        busy.setVisibility(View.GONE);
        refreshPicks();
        requestRender();
    }

    // ------------------------------------------------------------------ rendering

    private void requestRender() {
        if (srcPixels == null) return;
        if (player != null) stopPlayback();
        if (rendering) { dirty = true; return; }
        rendering = true;
        dirty = false;
        final Grade g = grade.copy();
        final int[] src = srcPixels;
        final int w = pw, h = ph;
        worker.execute(() -> {
            float[] lut = g.buildLut(LUT_N);
            int[] d = new int[src.length];
            Grade.applyLut(src, d, lut, LUT_N);
            Halation.apply(d, w, h, g.effectiveHalation(), g.halationSize);
            Grade.applyGrain(d, w, h, g.grain, 12345);
            Bitmap bm = Bitmap.createBitmap(d, w, h, Bitmap.Config.ARGB_8888);
            main.post(() -> {
                if (isDestroyed()) return;
                rendering = false;
                if (src == srcPixels) {
                    shown = bm;
                    if (!showOriginal) preview.setImageBitmap(bm);
                }
                if (dirty || src != srcPixels) requestRender();
            });
        });
    }

    private List<Effect> videoEffects(Grade g) {
        List<Effect> list = new ArrayList<>();
        float[] lut = g.buildLut(LUT_N);
        list.add(SingleColorLut.createFromCube(Grade.toMedia3Cube(lut, LUT_N)));
        if (g.effectiveHalation() > 0.001f || g.grain > 0.001f)
            list.add(new HalationEffect(g.effectiveHalation(), g.halationSize, g.grain));
        return list;
    }

    // ------------------------------------------------------------------ video playback

    private void togglePlay() {
        if (player != null) { stopPlayback(); return; }
        try {
            player = new ExoPlayer.Builder(this).build();
            player.addListener(new Player.Listener() {
                @Override public void onPlayerError(PlaybackException error) {
                    toast("Podgląd odtwarzania nie działa dla tego filmu. Zapis nadal powinien działać.");
                    stopPlayback();
                }
            });
            player.setVideoEffects(videoEffects(grade.copy()));
            playerView.setPlayer(player);
            player.setMediaItem(MediaItem.fromUri(uri));
            player.setRepeatMode(Player.REPEAT_MODE_ONE);
            player.prepare();
            player.seekTo(frameUs / 1000L);
            player.play();
            playerView.setVisibility(View.VISIBLE);
            preview.setVisibility(View.INVISIBLE);
            playBtn.setText("⏸");
        } catch (Exception e) {
            toast("Nie można odtworzyć: " + e.getMessage());
            stopPlayback();
        }
    }

    private void stopPlayback() {
        if (player != null) {
            player.release();
            player = null;
        }
        if (playerView != null) {
            playerView.setPlayer(null);
            playerView.setVisibility(View.GONE);
        }
        preview.setVisibility(View.VISIBLE);
        if (playBtn != null) playBtn.setText("▶");
    }

    // ------------------------------------------------------------------ picking colours

    private void onTap(float nx, float ny) {
        if (srcPixels == null) return;
        float near = 0.06f * Math.max(pw, ph);
        for (int i = 0; i < grade.picks.size(); i++) {
            Grade.Pick p = grade.picks.get(i);
            if (Math.hypot((p.nx - nx) * pw, (p.ny - ny) * ph) < near) {
                selectedPick = i;
                showTab(TAB_PICK);
                return;
            }
        }
        if (grade.picks.size() >= 6) {
            toast("Możesz zaznaczyć maksymalnie 6 kolorów. Usuń któryś, żeby dodać nowy.");
            showTab(TAB_PICK);
            return;
        }
        int cx = Math.round(nx * (pw - 1)), cy = Math.round(ny * (ph - 1));
        int rad = Math.max(2, Math.min(pw, ph) / 150);
        long sr = 0, sg = 0, sb = 0, n = 0;
        for (int y = Math.max(0, cy - rad); y <= Math.min(ph - 1, cy + rad); y++)
            for (int x = Math.max(0, cx - rad); x <= Math.min(pw - 1, cx + rad); x++) {
                int c = srcPixels[y * pw + x];
                sr += (c >> 16) & 255; sg += (c >> 8) & 255; sb += c & 255; n++;
            }
        int r = (int) (sr / n), g = (int) (sg / n), bl = (int) (sb / n);
        float[] hsv = new float[3];
        Color.RGBToHSV(r, g, bl, hsv);
        if (hsv[1] < 0.08f || hsv[2] < 0.05f) {
            toast("To miejsce jest prawie szare lub czarne. Stuknij w coś bardziej kolorowego (niebo, trawa, skóra).");
            return;
        }
        Grade.Pick p = new Grade.Pick();
        p.hue = hsv[0];
        p.nx = nx;
        p.ny = ny;
        p.color = Color.rgb(r, g, bl);
        grade.picks.add(p);
        selectedPick = grade.picks.size() - 1;
        showTab(TAB_PICK);
    }

    private void refreshPicks() {
        preview.setPicks(grade.picks, selectedPick, tab == TAB_PICK);
    }

    // ------------------------------------------------------------------ panels

    private void showTab(int t) {
        tab = t;
        for (Button b : tabButtons) {
            b.setBackground(rounded(((Integer) b.getTag()) == t ? ORANGE : CARD, 12));
        }
        panel.removeAllViews();
        switch (t) {
            case TAB_SIMPLE:
                if (simplePanel.getParent() != null) ((ViewGroup) simplePanel.getParent()).removeView(simplePanel);
                simplePanel.refreshAll();
                panel.addView(simplePanel);
                break;
            case TAB_STYLE: buildStyle(); break;
            case TAB_LIGHT:
                hint("Jasność obrazu. Stuknij nazwę suwaka, żeby go wyzerować.");
                slider("Ekspozycja", -1, 1, 0, () -> grade.exposure, v -> grade.exposure = v);
                slider("Kontrast", -1, 1, 0, () -> grade.contrast, v -> grade.contrast = v);
                slider("Cienie", -1, 1, 0, () -> grade.shadows, v -> grade.shadows = v);
                slider("Światła", -1, 1, 0, () -> grade.highlights, v -> grade.highlights = v);
                break;
            case TAB_COLOR:
                hint("Ogólny kolor całego obrazu.");
                slider("Temperatura (zimno ↔ ciepło)", -1, 1, 0, () -> grade.temperature, v -> grade.temperature = v);
                slider("Odcień (zieleń ↔ róż)", -1, 1, 0, () -> grade.tint, v -> grade.tint = v);
                slider("Nasycenie", -1, 1, 0, () -> grade.saturation, v -> grade.saturation = v);
                break;
            case TAB_WHEEL: buildWheel(); break;
            case TAB_PICK: buildPick(); break;
            case TAB_FX:
                hint("Halacja: czerwono-pomarańczowa poświata wokół jasnych miejsc, jak na kliszy filmowej.");
                slider("Halacja – siła", 0, 1, 0, () -> grade.halation, v -> grade.halation = v);
                slider("Halacja – rozmiar", 0, 1, 0.5f, () -> grade.halationSize, v -> grade.halationSize = v);
                break;
            default: break;
        }
        refreshPicks();
    }

    private void hint(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(0xFF9A9AA5);
        tv.setTextSize(13);
        tv.setPadding(0, dp(4), 0, dp(8));
        panel.addView(tv);
    }

    private void slider(String label, float min, float max, float def, Getter get, Setter set) {
        LinearLayout head = new LinearLayout(this);
        head.setPadding(0, dp(6), 0, 0);
        TextView name = new TextView(this);
        name.setText(label);
        name.setTextColor(Color.WHITE);
        name.setTextSize(15);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView val = new TextView(this);
        val.setTextColor(ORANGE);
        val.setTextSize(15);
        head.addView(val);
        panel.addView(head);

        SeekBar sb = new SeekBar(this);
        sb.setMax(200);
        tint(sb, ORANGE);
        sb.setProgress(Math.round((get.get() - min) / (max - min) * 200));
        val.setText(fmt(get.get(), min));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                float v = min + (max - min) * p / 200f;
                if (Math.abs(v - def) < 0.025f * (max - min)) v = def;
                set.set(v);
                val.setText(fmt(v, min));
                requestRender();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        head.setOnClickListener(v -> {
            set.set(def);
            sb.setProgress(Math.round((def - min) / (max - min) * 200));
            val.setText(fmt(def, min));
            requestRender();
        });
        panel.addView(sb);
    }

    private static String fmt(float v, float min) {
        int i = Math.round(v * 100);
        if (min < 0 && i > 0) return "+" + i;
        return String.valueOf(i);
    }

    private void buildStyle() {
        hint("Wybierz gotowy kinowy styl. Ustawia on suwaki i koła, więc potem możesz go dopracować w innych zakładkach.");
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < Presets.NAMES.length; i++) {
            final int idx = i;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(10), dp(10), dp(10), dp(10));
            GradientDrawable bg = rounded(CARD, 14);
            if (i == presetIndex) bg.setStroke(dp(2), ORANGE);
            card.setBackground(bg);
            View dot = new View(this);
            GradientDrawable dd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, Presets.DOTS[i]);
            dd.setShape(GradientDrawable.OVAL);
            dot.setBackground(dd);
            card.addView(dot, new LinearLayout.LayoutParams(dp(44), dp(44)));
            TextView tv = new TextView(this);
            tv.setText(Presets.NAMES[i]);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(12);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, dp(6), 0, 0);
            card.addView(tv, new LinearLayout.LayoutParams(dp(78), -2));
            card.setOnClickListener(v -> {
                presetIndex = idx;
                Presets.apply(idx, grade);
                showTab(TAB_STYLE);
                requestRender();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(8);
            row.addView(card, lp);
        }
        hs.addView(row);
        panel.addView(hs);

        TextView lutTitle = new TextView(this);
        lutTitle.setText("Własny LUT (.cube)");
        lutTitle.setTextColor(Color.WHITE);
        lutTitle.setTextSize(15);
        lutTitle.setTypeface(Typeface.DEFAULT_BOLD);
        lutTitle.setPadding(0, dp(16), 0, dp(4));
        panel.addView(lutTitle);
        if (grade.userLut == null) {
            hint("Masz plik LUT z internetu albo od kogoś? Wgraj go tutaj.");
            Button add = smallButton("Wgraj LUT", TEAL);
            add.setOnClickListener(v -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, REQ_LUT);
            });
            panel.addView(add, new LinearLayout.LayoutParams(-2, -2));
        } else {
            hint("Wczytany: " + grade.userLutName);
            slider("Siła LUT", 0, 1, 1, () -> grade.userLutStrength, v -> grade.userLutStrength = v);
            Button rm = smallButton("Usuń LUT", 0xFF3A3A44);
            rm.setOnClickListener(v -> {
                grade.userLut = null;
                grade.userLutName = null;
                showTab(TAB_STYLE);
                requestRender();
            });
            panel.addView(rm, new LinearLayout.LayoutParams(-2, -2));
        }
    }

    private void buildWheel() {
        hint("Przesuń kropkę w stronę koloru, który chcesz dodać. Im dalej od środka, tym mocniej. Środek = bez zmian.");
        LinearLayout seg = new LinearLayout(this);
        String[] names = {"Cienie", "Środek", "Światła"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button btn = smallButton(names[i], i == wheelIndex ? TEAL : CARD);
            btn.setOnClickListener(v -> { wheelIndex = idx; showTab(TAB_WHEEL); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.rightMargin = dp(6);
            seg.addView(btn, lp);
        }
        panel.addView(seg);
        ColorWheelView wheel = new ColorWheelView(this);
        wheel.setValue(grade.wheelHue[wheelIndex], grade.wheelAmt[wheelIndex]);
        wheel.setListener((h, a) -> {
            grade.wheelHue[wheelIndex] = h;
            grade.wheelAmt[wheelIndex] = a;
            requestRender();
        });
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, -2);
        wlp.topMargin = dp(8);
        panel.addView(wheel, wlp);
        Button reset = smallButton("Wyzeruj to koło", 0xFF3A3A44);
        reset.setOnClickListener(v -> {
            grade.wheelAmt[wheelIndex] = 0;
            showTab(TAB_WHEEL);
            requestRender();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
        rlp.gravity = Gravity.CENTER_HORIZONTAL;
        rlp.topMargin = dp(6);
        panel.addView(reset, rlp);
    }

    private void buildPick() {
        if (grade.picks.isEmpty()) {
            TextView big = new TextView(this);
            big.setText("👆 Stuknij palcem w obraz,\nw kolor który chcesz zmienić");
            big.setTextColor(Color.WHITE);
            big.setTextSize(18);
            big.setGravity(Gravity.CENTER);
            big.setPadding(0, dp(24), 0, dp(10));
            panel.addView(big);
            hint("Np. stuknij w niebo i zrób je bardziej turkusowe, w trawę żeby była złota, albo w skórę żeby była cieplejsza. Zmieni się tylko ten kolor.");
            return;
        }
        if (selectedPick < 0 || selectedPick >= grade.picks.size()) selectedPick = grade.picks.size() - 1;
        hint("Twoje kolory (stuknij w obraz, żeby dodać kolejny):");
        LinearLayout chips = new LinearLayout(this);
        for (int i = 0; i < grade.picks.size(); i++) {
            final int idx = i;
            View chip = new View(this);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(grade.picks.get(i).color);
            d.setStroke(dp(i == selectedPick ? 3 : 1), i == selectedPick ? Color.WHITE : 0xFF555555);
            chip.setBackground(d);
            chip.setOnClickListener(v -> { selectedPick = idx; showTab(TAB_PICK); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(38), dp(38));
            lp.rightMargin = dp(10);
            chips.addView(chip, lp);
        }
        panel.addView(chips);
        final Grade.Pick p = grade.picks.get(selectedPick);
        slider("Zmień kolor (odcień)", -1, 1, 0, () -> p.dHue, v -> p.dHue = v);
        slider("Nasycenie tego koloru", -1, 1, 0, () -> p.dSat, v -> p.dSat = v);
        slider("Jasność tego koloru", -1, 1, 0, () -> p.dLum, v -> p.dLum = v);
        Button rm = smallButton("Usuń ten kolor", 0xFF3A3A44);
        rm.setOnClickListener(v -> {
            grade.picks.remove(p);
            selectedPick = grade.picks.size() - 1;
            showTab(TAB_PICK);
            requestRender();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(10);
        panel.addView(rm, lp);
    }

    // ------------------------------------------------------------------ LUT import

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_REF && res == RESULT_OK && data != null && data.getData() != null) {
            loadReference(data.getData());
            return;
        }
        if (req != REQ_LUT || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri lutUri = data.getData();
        worker.execute(() -> {
            try (InputStream in = getContentResolver().openInputStream(lutUri);
                 BufferedReader br = new BufferedReader(new InputStreamReader(in))) {
                int[] size = new int[1];
                float[] lut = Grade.parseCube(br, size);
                String name = displayName(lutUri);
                main.post(() -> {
                    grade.userLut = lut;
                    grade.userLutSize = size[0];
                    grade.userLutName = name;
                    grade.userLutStrength = 1f;
                    showTab(TAB_STYLE);
                    requestRender();
                });
            } catch (Exception e) {
                main.post(() -> toast("To nie jest poprawny plik .cube: " + e.getMessage()));
            }
        });
    }

    private void loadReference(Uri u) {
        worker.execute(() -> {
            try {
                ImageDecoder.Source src = ImageDecoder.createSource(getContentResolver(), u);
                Bitmap bm = ImageDecoder.decodeBitmap(src, (d, info, x) -> {
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    float k = 320f / Math.max(w, h);
                    if (k < 1) d.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
                });
                bm = toArgb(bm);
                int w = bm.getWidth(), h = bm.getHeight();
                int[] px = new int[w * h];
                bm.getPixels(px, 0, w, 0, 0, w, h);
                final Bitmap thumb = bm;
                main.post(() -> {
                    simplePanel.setReference(px, thumb);
                    showTab(TAB_SIMPLE);
                });
            } catch (Exception e) {
                main.post(() -> toast("Nie można wczytać obrazu: " + e.getMessage()));
            }
        });
    }

    private String displayName(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {}
        return "LUT";
    }

    // ------------------------------------------------------------------ saving

    private String fileName(String ext) {
        return "CineKolor_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ext;
    }

    private void save() {
        if (saving || srcPixels == null) return;
        stopPlayback();
        saving = true;
        busy.setText("Zapisywanie…");
        busy.setVisibility(View.VISIBLE);
        if (video) saveVideo(); else savePhoto();
    }

    private void done(String msg) {
        saving = false;
        busy.setVisibility(View.GONE);
        toast(msg);
    }

    private void savePhoto() {
        final Grade g = grade.copy();
        worker.execute(() -> {
            try {
                Bitmap bm = decodePhoto(4096);
                int w = bm.getWidth(), h = bm.getHeight();
                int[] px = new int[w * h];
                bm.getPixels(px, 0, w, 0, 0, w, h);
                float[] lut = g.buildLut(LUT_N);
                Grade.applyLut(px, px, lut, LUT_N);
                Halation.apply(px, w, h, g.effectiveHalation(), g.halationSize);
                Grade.applyGrain(px, w, h, g.grain, System.nanoTime());
                bm.setPixels(px, 0, w, 0, 0, w, h);

                ContentResolver cr = getContentResolver();
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName(".jpg"));
                cv.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CineKolor");
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri out = cr.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv);
                if (out == null) throw new Exception("brak miejsca w galerii");
                try (OutputStream os = cr.openOutputStream(out)) {
                    bm.compress(Bitmap.CompressFormat.JPEG, 95, os);
                }
                cv.clear();
                cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(out, cv, null, null);
                bm.recycle();
                main.post(() -> done("Zapisano zdjęcie w galerii (folder CineKolor) ✅"));
            } catch (Throwable e) {
                main.post(() -> done("Nie udało się zapisać: " + e.getMessage()));
            }
        });
    }

    private void saveVideo() {
        final File outFile = new File(getCacheDir(), "eksport.mp4");
        //noinspection ResultOfMethodCallIgnored
        outFile.delete();
        try {
            EditedMediaItem item = new EditedMediaItem.Builder(MediaItem.fromUri(uri))
                    .setEffects(new Effects(new ArrayList<>(), videoEffects(grade.copy())))
                    .build();
            Composition comp = new Composition.Builder(new EditedMediaItemSequence(item))
                    .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                    .build();
            transformer = new Transformer.Builder(this)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .addListener(new Transformer.Listener() {
                        @Override
                        public void onCompleted(Composition composition, ExportResult result) {
                            transformer = null;
                            busy.setText("Kopiowanie do galerii…");
                            copyVideoToGallery(outFile);
                        }

                        @Override
                        public void onError(Composition composition, ExportResult result, ExportException e) {
                            transformer = null;
                            done("Błąd zapisu filmu: " + e.getMessage());
                        }
                    })
                    .build();
            transformer.start(comp, outFile.getAbsolutePath());
            pollProgress();
        } catch (Exception e) {
            transformer = null;
            done("Błąd zapisu filmu: " + e.getMessage());
        }
    }

    private void pollProgress() {
        main.postDelayed(() -> {
            if (transformer == null || isDestroyed()) return;
            ProgressHolder holder = new ProgressHolder();
            if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                busy.setText("Zapisywanie filmu… " + holder.progress + "%");
            }
            pollProgress();
        }, 400);
    }

    private void copyVideoToGallery(File f) {
        worker.execute(() -> {
            try {
                ContentResolver cr = getContentResolver();
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName(".mp4"));
                cv.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/CineKolor");
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri out = cr.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv);
                if (out == null) throw new Exception("brak miejsca w galerii");
                try (InputStream in = new FileInputStream(f); OutputStream os = cr.openOutputStream(out)) {
                    byte[] buf = new byte[1 << 16];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
                cv.clear();
                cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(out, cv, null, null);
                //noinspection ResultOfMethodCallIgnored
                f.delete();
                main.post(() -> done("Zapisano film w galerii (folder CineKolor) ✅"));
            } catch (Exception e) {
                main.post(() -> done("Nie udało się zapisać: " + e.getMessage()));
            }
        });
    }

    // ------------------------------------------------------------------ cleanup

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null) stopPlayback();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (transformer != null) transformer.cancel();
        if (player != null) player.release();
        worker.execute(() -> {
            try { if (retriever != null) retriever.release(); } catch (Exception ignored) {}
        });
        worker.shutdown();
        if (simplePanel != null) simplePanel.release();
    }
}
