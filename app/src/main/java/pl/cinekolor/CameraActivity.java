package pl.cinekolor;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CaptureRequest;
import android.net.Uri;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.camera2.interop.Camera2CameraControl;
import androidx.camera.camera2.interop.CaptureRequestOptions;
import androidx.camera.core.AspectRatio;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.DisplayOrientedMeteringPointFactory;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.MeteringPoint;
import androidx.camera.core.Preview;
import androidx.camera.core.UseCase;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.video.FallbackStrategy;
import androidx.camera.video.FileOutputOptions;
import androidx.camera.video.PendingRecording;
import androidx.camera.video.Quality;
import androidx.camera.video.QualitySelector;
import androidx.camera.video.Recorder;
import androidx.camera.video.Recording;
import androidx.camera.video.VideoCapture;
import androidx.camera.video.VideoRecordEvent;
import androidx.core.content.ContextCompat;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.transformer.Transformer;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Live camera in a "pro camera" style (dark HUD with tappable values on top,
 * tool bar and big record button at the bottom).
 * Set the look while watching the picture, lock it, then film or shoot.
 * Follows how the phone is held: landscape clips are saved landscape.
 */
@UnstableApi
public class CameraActivity extends ComponentActivity {

    private static final int RED = 0xFFE5383B;
    private static final int ORANGE = GradePanel.ORANGE;
    private static final int HUD_BG = 0xB3000000;
    private static final int GREY = 0xFF9A9AA2;

    private GLSurfaceView glView;
    private CameraRenderer renderer;
    private final Grade grade = new Grade();
    private GradePanel gradePanel;
    private SimplePanel simplePanel;
    private boolean proMode;
    private View hudScroll, toolsRow;
    private boolean snapLoop;

    private boolean videoMode;
    private boolean backCamera = true;
    private boolean locked;
    private boolean saving;
    private int openTool = -1;          // which bottom tool has its panel open
    private String quickKey;            // which HUD value has its quick slider open

    private SurfaceTexture surfaceTexture;
    private ProcessCameraProvider provider;
    private Camera camera;
    private ImageCapture imageCapture;
    private VideoCapture<Recorder> videoCapture;
    private Recording recording;
    private File lastRaw;
    private boolean lastRawVideo;
    private Transformer transformer;

    // orientation
    private OrientationEventListener orientationListener;
    private int targetRotation = Surface.ROTATION_0;
    private float iconRotation = 0;
    private final List<View> rotatingViews = new ArrayList<>();

    // views
    private LinearLayout hudRow;
    private LinearLayout quickBar;
    private TextView quickLabel, quickValue;
    private SeekBar quickSeek;
    private TextView recBadge, busy, lockHint;
    private View shutter;
    private TextView lockBtn, modeBtn, editBtn, flipBtn;
    private final List<TextView> toolButtons = new ArrayList<>();

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService lutWorker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Executor mainExec;
    private boolean lutBusy, lutDirty;

    private static final String[] TOOL_NAMES = {"STYLE", "OBRAZ", "BALANS", "KOŁA", "KOLOR 👆", "EFEKTY"};
    private static final int[] TOOL_TABS = {
            GradePanel.TAB_STYLE, GradePanel.TAB_LIGHT, GradePanel.TAB_COLOR,
            GradePanel.TAB_WHEEL, GradePanel.TAB_PICK, GradePanel.TAB_FX};

    private final ActivityResultLauncher<String> refLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> { if (uri != null) loadReference(uri); });

    private final ActivityResultLauncher<String[]> permLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), res -> {
                if (hasCamera()) bindCamera();
                else {
                    Toast.makeText(this, "Bez dostępu do aparatu kamera nie zadziała.", Toast.LENGTH_LONG).show();
                    finish();
                }
            });

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        mainExec = ContextCompat.getMainExecutor(this);
        videoMode = getIntent().getBooleanExtra("video", true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildUi();
        simplePanel.selectPreset(1);
        gradePanel.presetIndex = 1;
        gradeChanged();
        updateUi();
        orientationListener = new OrientationEventListener(this) {
            @Override public void onOrientationChanged(int o) { onDeviceOrientation(o); }
        };
        if (!hasCamera()) {
            permLauncher.launch(new String[] {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO});
        }
    }

    private boolean hasCamera() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasAudio() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable rounded(int color, float r) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(r));
        return d;
    }

    private TextView label(String text, float size, int color, boolean mono) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (mono) t.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        return t;
    }

    /** Round-ish dark button with small text, like pro camera apps. */
    private TextView iconButton(String text) {
        TextView t = label(text, 12, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(0xCC1A1A1F, 14));
        t.setPadding(dp(4), dp(4), dp(4), dp(4));
        rotatingViews.add(t);
        return t;
    }

    // ------------------------------------------------------------------ UI

    @SuppressLint("ClickableViewAccessibility")
    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(2);
        renderer = new CameraRenderer(glView, st -> {
            surfaceTexture = st;
            bindCamera();
        });
        glView.setRenderer(renderer);
        glView.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        glView.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) onPreviewTap(e.getX(), e.getY());
            return true;
        });
        root.addView(glView, new FrameLayout.LayoutParams(-1, -1));

        // ---------- top: HUD with tappable values
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);

        LinearLayout hudBar = new LinearLayout(this);
        hudBar.setGravity(Gravity.CENTER_VERTICAL);
        hudBar.setBackgroundColor(HUD_BG);
        hudBar.setPadding(dp(6), dp(26), dp(6), dp(6));
        TextView close = iconButton("✕");
        close.setOnClickListener(v -> finish());
        hudBar.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hudRow = new LinearLayout(this);
        hudRow.setGravity(Gravity.CENTER_VERTICAL);
        hs.addView(hudRow);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, -2, 1);
        hlp.leftMargin = dp(6);
        hudBar.addView(hs, hlp);
        hudScroll = hs;
        top.addView(hudBar);

        // quick slider (opens under the HUD when a value is tapped)
        quickBar = new LinearLayout(this);
        quickBar.setGravity(Gravity.CENTER_VERTICAL);
        quickBar.setBackgroundColor(0xD9000000);
        quickBar.setPadding(dp(14), dp(6), dp(8), dp(6));
        quickLabel = label("", 12, GREY, true);
        quickBar.addView(quickLabel, new LinearLayout.LayoutParams(dp(84), -2));
        quickSeek = new SeekBar(this);
        quickSeek.setMax(200);
        quickSeek.setProgressTintList(ColorStateList.valueOf(ORANGE));
        quickSeek.setThumbTintList(ColorStateList.valueOf(ORANGE));
        quickBar.addView(quickSeek, new LinearLayout.LayoutParams(0, -2, 1));
        quickValue = label("", 14, ORANGE, true);
        quickValue.setGravity(Gravity.END);
        quickBar.addView(quickValue, new LinearLayout.LayoutParams(dp(50), -2));
        TextView qClose = label("  ✕", 16, Color.WHITE, true);
        qClose.setOnClickListener(v -> { quickKey = null; updateUi(); });
        quickBar.addView(qClose);
        quickSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser || quickKey == null) return;
                float[] r = range(quickKey);
                float v = r[0] + (r[1] - r[0]) * p / 200f;
                if (Math.abs(v - r[2]) < 0.025f * (r[1] - r[0])) v = r[2];
                setValue(quickKey, v);
                quickValue.setText(fmtKey(quickKey));
                gradeChanged();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        top.addView(quickBar);

        recBadge = label("", 15, Color.WHITE, true);
        recBadge.setBackground(rounded(RED, 8));
        recBadge.setPadding(dp(12), dp(4), dp(12), dp(4));
        LinearLayout.LayoutParams rb = new LinearLayout.LayoutParams(-2, -2);
        rb.gravity = Gravity.CENTER_HORIZONTAL;
        rb.topMargin = dp(8);
        top.addView(recBadge, rb);

        lockHint = label("🔒 ZABLOKOWANE", 12, ORANGE, true);
        lockHint.setBackground(rounded(0xB3000000, 8));
        lockHint.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams lh = new LinearLayout.LayoutParams(-2, -2);
        lh.gravity = Gravity.CENTER_HORIZONTAL;
        lh.topMargin = dp(8);
        top.addView(lockHint, lh);

        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // ---------- bottom: panel, tool bar, controls
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);

        simplePanel = new SimplePanel(this, grade, new SimplePanel.Host() {
            @Override public void onGradeChanged() {
                gradePanel.presetIndex = Math.max(0, simplePanel.presetIndex);
                gradeChanged();
            }
            @Override public void onPickReference() {
                if (locked) { lockedToast(); return; }
                refLauncher.launch("image/*");
            }
            @Override public void onOpenPro() { proMode = true; updateUi(); }
        });
        simplePanel.setBackgroundColor(0xE60E0E12);
        bottom.addView(simplePanel);

        gradePanel = new GradePanel(this, grade, () -> { gradeChanged(); refreshHud(); });
        gradePanel.setTabsVisible(false);
        gradePanel.setBackgroundColor(0xE60E0E12);
        bottom.addView(gradePanel);

        LinearLayout tools = new LinearLayout(this);
        tools.setBackgroundColor(HUD_BG);
        tools.setPadding(dp(4), dp(6), dp(4), dp(6));
        toolsRow = tools;
        TextView simpleBtn = label("◀ PROSTY", 11, GradePanel.TEAL, true);
        simpleBtn.setGravity(Gravity.CENTER);
        simpleBtn.setPadding(dp(6), dp(8), dp(6), dp(8));
        simpleBtn.setOnClickListener(v -> {
            proMode = false;
            openTool = -1;
            quickKey = null;
            simplePanel.refreshAll();
            updateUi();
        });
        tools.addView(simpleBtn);
        for (int i = 0; i < TOOL_NAMES.length; i++) {
            final int idx = i;
            TextView t = label(TOOL_NAMES[i], 11, Color.WHITE, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(8), 0, dp(8));
            t.setOnClickListener(v -> toggleTool(idx));
            tools.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            toolButtons.add(t);
        }
        bottom.addView(tools);

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setBackgroundColor(0xF2000000);
        controls.setPadding(dp(12), dp(12), dp(12), dp(22));

        editBtn = iconButton("EDYTUJ\nOSTATNIE");
        editBtn.setTextSize(10);
        editBtn.setOnClickListener(v -> editLast());
        controls.addView(editBtn, new LinearLayout.LayoutParams(dp(64), dp(56)));
        flipBtn = iconButton("⟲\nKAMERA");
        flipBtn.setTextSize(10);
        flipBtn.setOnClickListener(v -> {
            if (recording != null) return;
            backCamera = !backCamera;
            bindCamera();
        });
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(dp(56), dp(56));
        flp.leftMargin = dp(8);
        controls.addView(flipBtn, flp);
        controls.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        shutter = new View(this);
        shutter.setOnClickListener(v -> onShutter());
        controls.addView(shutter, new LinearLayout.LayoutParams(dp(78), dp(78)));
        controls.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        lockBtn = iconButton("🔓\nLOCK");
        lockBtn.setTextSize(11);
        lockBtn.setOnClickListener(v -> toggleLock());
        controls.addView(lockBtn, new LinearLayout.LayoutParams(dp(56), dp(56)));
        modeBtn = iconButton("");
        modeBtn.setTextSize(10);
        modeBtn.setOnClickListener(v -> setMode(!videoMode));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(64), dp(56));
        mlp.leftMargin = dp(8);
        controls.addView(modeBtn, mlp);
        bottom.addView(controls);

        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        busy = label("", 16, Color.WHITE, false);
        busy.setGravity(Gravity.CENTER);
        busy.setBackground(rounded(0xCC000000, 14));
        busy.setPadding(dp(20), dp(14), dp(20), dp(14));
        busy.setVisibility(View.GONE);
        root.addView(busy, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        setContentView(root);
        refreshHud();
    }

    // ---------- HUD values

    private static final String[] HUD_KEYS = {"STYL", "EV", "KONTRAST", "TEMP", "ODCIEŃ", "NASYC", "CIENIE", "ŚWIATŁA", "HALACJA"};

    /** min, max, default */
    private float[] range(String key) {
        if ("HALACJA".equals(key)) return new float[] {0, 1, 0};
        return new float[] {-1, 1, 0};
    }

    private float getValue(String key) {
        switch (key) {
            case "EV": return grade.exposure;
            case "KONTRAST": return grade.contrast;
            case "TEMP": return grade.temperature;
            case "ODCIEŃ": return grade.tint;
            case "NASYC": return grade.saturation;
            case "CIENIE": return grade.shadows;
            case "ŚWIATŁA": return grade.highlights;
            case "HALACJA": return grade.halation;
            default: return 0;
        }
    }

    private void setValue(String key, float v) {
        switch (key) {
            case "EV": grade.exposure = v; break;
            case "KONTRAST": grade.contrast = v; break;
            case "TEMP": grade.temperature = v; break;
            case "ODCIEŃ": grade.tint = v; break;
            case "NASYC": grade.saturation = v; break;
            case "CIENIE": grade.shadows = v; break;
            case "ŚWIATŁA": grade.highlights = v; break;
            case "HALACJA": grade.halation = v; break;
            default: break;
        }
        refreshHud();
    }

    private String fmtKey(String key) {
        float v = getValue(key);
        if ("EV".equals(key)) return String.format(Locale.US, "%+.1f", v * 1.5f);
        if ("TEMP".equals(key)) {
            // show a camera-like kelvin number: 5600K neutral, warmer = higher
            int k = Math.round((5600 + v * 2400) / 50f) * 50;
            return k + "K";
        }
        int i = Math.round(v * 100);
        if (range(key)[0] < 0 && i > 0) return "+" + i;
        return String.valueOf(i);
    }

    private void refreshHud() {
        if (hudRow == null) return;
        hudRow.removeAllViews();
        for (String key : HUD_KEYS) {
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.VERTICAL);
            chip.setPadding(dp(10), dp(2), dp(10), dp(2));
            boolean active = key.equals(quickKey) || ("STYL".equals(key) && openTool == 0);
            if (active) chip.setBackground(rounded(0x33FF8A3D, 6));
            TextView k = label(key, 9, GREY, true);
            String val = "STYL".equals(key) ? Presets.NAMES[gradePanel == null ? 0 : gradePanel.presetIndex].toUpperCase(Locale.ROOT)
                    : fmtKey(key);
            boolean changed = !"STYL".equals(key) && Math.abs(getValue(key) - range(key)[2]) > 0.001f;
            TextView v = label(val, 14, active || changed ? ORANGE : Color.WHITE, true);
            chip.addView(k);
            chip.addView(v);
            chip.setOnClickListener(x -> onHudTap(key));
            hudRow.addView(chip);
        }
    }

    private void onHudTap(String key) {
        if (locked) { lockedToast(); return; }
        if (recording != null) return;
        if ("STYL".equals(key)) { toggleTool(0); return; }
        quickKey = key.equals(quickKey) ? null : key;
        if (quickKey != null) {
            float[] r = range(key);
            quickLabel.setText(key);
            quickSeek.setProgress(Math.round((getValue(key) - r[0]) / (r[1] - r[0]) * 200));
            quickValue.setText(fmtKey(key));
        }
        updateUi();
    }

    private void toggleTool(int i) {
        if (locked) { lockedToast(); return; }
        if (recording != null) return;
        openTool = openTool == i ? -1 : i;
        if (openTool >= 0) gradePanel.showTab(TOOL_TABS[openTool]);
        updateUi();
    }

    private void lockedToast() {
        Toast.makeText(this, "Ustawienia są zablokowane – naciśnij 🔒 LOCK, żeby odblokować", Toast.LENGTH_SHORT).show();
    }

    private void updateUi() {
        boolean rec = recording != null;
        gradePanel.setVisibility(proMode && openTool >= 0 && !locked && !rec ? View.VISIBLE : View.GONE);
        quickBar.setVisibility(proMode && quickKey != null && !locked && !rec ? View.VISIBLE : View.GONE);
        simplePanel.setVisibility(!proMode && !locked && !rec ? View.VISIBLE : View.GONE);
        toolsRow.setVisibility(proMode && !rec ? View.VISIBLE : View.GONE);
        hudScroll.setVisibility(proMode ? View.VISIBLE : View.INVISIBLE);
        for (int i = 0; i < toolButtons.size(); i++) {
            TextView t = toolButtons.get(i);
            t.setTextColor(i == openTool ? ORANGE : (locked ? 0xFF555555 : Color.WHITE));
        }
        lockBtn.setText(locked ? "🔒\nLOCK" : "🔓\nLOCK");
        lockBtn.setTextColor(locked ? Color.BLACK : Color.WHITE);
        lockBtn.setBackground(rounded(locked ? ORANGE : 0xCC1A1A1F, 14));
        lockHint.setVisibility(locked && !rec ? View.VISIBLE : View.GONE);
        modeBtn.setText(videoMode ? "● WIDEO\n○ FOTO" : "○ WIDEO\n● FOTO");
        modeBtn.setAlpha(rec ? 0.35f : 1f);
        flipBtn.setAlpha(rec ? 0.35f : 1f);
        editBtn.setVisibility(lastRaw != null ? View.VISIBLE : View.INVISIBLE);
        recBadge.setVisibility(rec ? View.VISIBLE : View.GONE);

        GradientDrawable s = new GradientDrawable();
        if (videoMode && rec) {
            s.setShape(GradientDrawable.RECTANGLE);
            s.setCornerRadius(dp(12));
            s.setColor(RED);
            s.setStroke(dp(6), Color.WHITE);
        } else {
            s.setShape(GradientDrawable.OVAL);
            s.setColor(videoMode ? RED : Color.WHITE);
            s.setStroke(dp(6), videoMode ? Color.WHITE : 0xFF888888);
        }
        shutter.setBackground(s);
        shutter.setAlpha(saving ? 0.4f : 1f);
        refreshHud();
    }

    private void setMode(boolean video) {
        if (recording != null || videoMode == video) return;
        videoMode = video;
        updateUi();
        bindCamera();
    }

    private void toggleLock() {
        if (recording != null) return;
        locked = !locked;
        if (locked) { openTool = -1; quickKey = null; }
        applyAeAwbLock(locked);
        updateUi();
        Toast.makeText(this, locked
                ? "Zablokowane: kolory, ekspozycja i balans bieli się nie zmienią"
                : "Odblokowane – możesz zmieniać ustawienia", Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ orientation

    private void onDeviceOrientation(int o) {
        if (o == OrientationEventListener.ORIENTATION_UNKNOWN) return;
        int snapped;
        if (o >= 45 && o < 135) snapped = 90;
        else if (o >= 135 && o < 225) snapped = 180;
        else if (o >= 225 && o < 315) snapped = 270;
        else snapped = 0;
        int rot;
        switch (snapped) {
            case 90: rot = Surface.ROTATION_270; break;
            case 180: rot = Surface.ROTATION_180; break;
            case 270: rot = Surface.ROTATION_90; break;
            default: rot = Surface.ROTATION_0; break;
        }
        // the orientation of a clip is fixed when recording starts
        if (recording == null && rot != targetRotation) {
            targetRotation = rot;
            if (videoCapture != null) videoCapture.setTargetRotation(rot);
            if (imageCapture != null) imageCapture.setTargetRotation(rot);
        }
        // turn the buttons so their text stays upright (shortest way round)
        float want = -snapped;
        float diff = ((want - iconRotation) % 360 + 540) % 360 - 180;
        if (Math.abs(diff) > 1) {
            iconRotation += diff;
            for (View v : rotatingViews) v.animate().rotation(iconRotation).setDuration(250).start();
        }
    }

    // ------------------------------------------------------------------ grade -> GPU

    private void gradeChanged() {
        renderer.setHalation(grade.effectiveHalation(), grade.halationSize);
        renderer.setGrain(grade.grain);
        refreshHud();
        if (lutBusy) { lutDirty = true; return; }
        lutBusy = true;
        final Grade g = grade.copy();
        lutWorker.execute(() -> {
            float[] lut = g.buildLut(33);
            renderer.setLut(lut, 33);
            main.post(() -> {
                lutBusy = false;
                if (lutDirty) {
                    lutDirty = false;
                    gradeChanged();
                }
            });
        });
    }

    private void onPreviewTap(float x, float y) {
        if (locked || recording != null) return;
        if (proMode && openTool >= 0 && TOOL_TABS[openTool] == GradePanel.TAB_PICK) {
            renderer.requestPick(x, y, (rgb, nx, ny) -> {
                gradePanel.addPick(rgb, nx, ny);
                gradeChanged();
            });
            return;
        }
        if (camera == null) return;
        try {
            DisplayOrientedMeteringPointFactory f = new DisplayOrientedMeteringPointFactory(
                    glView.getDisplay(), camera.getCameraInfo(), glView.getWidth(), glView.getHeight());
            MeteringPoint p = f.createPoint(x, y);
            camera.getCameraControl().startFocusAndMetering(new FocusMeteringAction.Builder(p).build());
        } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------------ camera

    private void bindCamera() {
        if (surfaceTexture == null || !hasCamera() || isFinishing()) return;
        ListenableFuture<ProcessCameraProvider> f = ProcessCameraProvider.getInstance(this);
        f.addListener(() -> {
            try {
                provider = f.get();
                bindUseCases();
            } catch (Exception e) {
                Toast.makeText(this, "Nie można włączyć kamery: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }, mainExec);
    }

    private void bindUseCases() {
        if (provider == null || surfaceTexture == null) return;
        provider.unbindAll();
        final SurfaceTexture st = surfaceTexture;
        int ratio = videoMode ? AspectRatio.RATIO_16_9 : AspectRatio.RATIO_4_3;
        Preview preview = new Preview.Builder().setTargetAspectRatio(ratio).build();
        preview.setSurfaceProvider(mainExec, request -> {
            Size res = request.getResolution();
            renderer.setBufferSize(res.getWidth(), res.getHeight());
            st.setDefaultBufferSize(res.getWidth(), res.getHeight());
            Surface surface = new Surface(st);
            request.setTransformationInfoListener(mainExec, info -> {
                renderer.setRotation(info.getRotationDegrees());
                glView.requestRender();
            });
            request.provideSurface(surface, mainExec, result -> surface.release());
        });
        renderer.setMirror(!backCamera);

        UseCase second;
        if (videoMode) {
            Recorder rec = new Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.FHD,
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD)))
                    .build();
            videoCapture = new VideoCapture.Builder<>(rec).setTargetRotation(targetRotation).build();
            imageCapture = null;
            second = videoCapture;
        } else {
            imageCapture = new ImageCapture.Builder()
                    .setTargetAspectRatio(ratio)
                    .setTargetRotation(targetRotation)
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build();
            videoCapture = null;
            second = imageCapture;
        }
        CameraSelector sel = backCamera ? CameraSelector.DEFAULT_BACK_CAMERA : CameraSelector.DEFAULT_FRONT_CAMERA;
        try {
            camera = provider.bindToLifecycle(this, sel, preview, second);
            if (locked) applyAeAwbLock(true);
        } catch (Exception e) {
            Toast.makeText(this, "Kamera niedostępna: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void applyAeAwbLock(boolean lock) {
        if (camera == null) return;
        try {
            Camera2CameraControl.from(camera.getCameraControl()).setCaptureRequestOptions(
                    new CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, lock)
                            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, lock)
                            .build());
        } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------------ capture

    private void onShutter() {
        if (saving) {
            Toast.makeText(this, "Poczekaj, aż poprzedni plik się zapisze.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (videoMode) {
            if (recording != null) {
                recording.stop();
                return;
            }
            startRecording();
        } else {
            takePhoto();
        }
    }

    @SuppressLint("MissingPermission")
    private void startRecording() {
        if (videoCapture == null) return;
        openTool = -1;
        quickKey = null;
        videoCapture.setTargetRotation(targetRotation);
        File f = new File(getCacheDir(), "nagranie_" + System.currentTimeMillis() + ".mp4");
        FileOutputOptions opts = new FileOutputOptions.Builder(f).build();
        PendingRecording pr = videoCapture.getOutput().prepareRecording(this, opts);
        if (hasAudio()) pr = pr.withAudioEnabled();
        recording = pr.start(mainExec, ev -> {
            if (ev instanceof VideoRecordEvent.Status) {
                long s = ev.getRecordingStats().getRecordedDurationNanos() / 1_000_000_000L;
                recBadge.setText(String.format(Locale.US, "● REC  %02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60));
            } else if (ev instanceof VideoRecordEvent.Finalize) {
                recording = null;
                updateUi();
                if (f.exists() && f.length() > 0) onCaptured(f, true);
                else Toast.makeText(this, "Nagranie się nie udało", Toast.LENGTH_LONG).show();
            }
        });
        recBadge.setText("● REC  00:00:00");
        updateUi();
    }

    private void takePhoto() {
        if (imageCapture == null) return;
        imageCapture.setTargetRotation(targetRotation);
        File f = new File(getCacheDir(), "zdjecie_" + System.currentTimeMillis() + ".jpg");
        ImageCapture.Metadata md = new ImageCapture.Metadata();
        md.setReversedHorizontal(!backCamera);
        ImageCapture.OutputFileOptions opts = new ImageCapture.OutputFileOptions.Builder(f).setMetadata(md).build();
        shutter.animate().scaleX(0.85f).scaleY(0.85f).setDuration(80)
                .withEndAction(() -> shutter.animate().scaleX(1f).scaleY(1f).setDuration(80)).start();
        imageCapture.takePicture(opts, mainExec, new ImageCapture.OnImageSavedCallback() {
            @Override public void onImageSaved(ImageCapture.OutputFileResults r) { onCaptured(f, false); }
            @Override public void onError(ImageCaptureException e) {
                Toast.makeText(CameraActivity.this, "Nie udało się zrobić zdjęcia: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Saves the capture with the current colours into the gallery. */
    private void onCaptured(File f, boolean isVideo) {
        lastRaw = f;
        lastRawVideo = isVideo;
        saving = true;
        updateUi();
        busy.setText(isVideo ? "Nakładam kolory na film…" : "Zapisywanie zdjęcia…");
        busy.setVisibility(View.VISIBLE);
        Grade g = grade.copy();
        MediaSaver.Done done = (ok, msg) -> {
            saving = false;
            transformer = null;
            busy.setVisibility(View.GONE);
            updateUi();
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        };
        if (isVideo) {
            try {
                transformer = MediaSaver.saveVideo(this, Uri.fromFile(f), g, worker,
                        p -> busy.setText("Nakładam kolory na film… " + p + "%"), done);
            } catch (Exception e) {
                done.done(false, "Błąd zapisu filmu: " + e.getMessage());
            }
        } else {
            MediaSaver.savePhoto(this, Uri.fromFile(f), g, worker, done);
        }
    }

    private void editLast() {
        if (lastRaw == null || recording != null) return;
        Intent i = new Intent(this, EditorActivity.class);
        i.setData(Uri.fromFile(lastRaw));
        i.putExtra("video", lastRawVideo);
        i.putExtra("grade", grade.copy());
        i.putExtra("preset", gradePanel.presetIndex);
        startActivity(i);
    }

    // ------------------------------------------------------------------ thumbnails / film still

    private final Runnable snapTask = new Runnable() {
        @Override public void run() {
            if (!snapLoop) return;
            if (camera != null && recording == null && !locked && !proMode && !saving) {
                renderer.requestSnapshot((px, w, h) -> simplePanel.setSource(px, w, h));
            }
            main.postDelayed(this, simplePanel.hasSource() ? 5000 : 1200);
        }
    };

    private void loadReference(Uri uri) {
        worker.execute(() -> {
            try {
                android.graphics.ImageDecoder.Source src =
                        android.graphics.ImageDecoder.createSource(getContentResolver(), uri);
                android.graphics.Bitmap bm = android.graphics.ImageDecoder.decodeBitmap(src, (d, info, x) -> {
                    d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    float k = 320f / Math.max(w, h);
                    if (k < 1) d.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
                });
                if (bm.getConfig() != android.graphics.Bitmap.Config.ARGB_8888)
                    bm = bm.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                int w = bm.getWidth(), h = bm.getHeight();
                int[] px = new int[w * h];
                bm.getPixels(px, 0, w, 0, 0, w, h);
                final android.graphics.Bitmap thumb = bm;
                main.post(() -> simplePanel.setReference(px, thumb));
            } catch (Exception e) {
                main.post(() -> Toast.makeText(this, "Nie można wczytać obrazu: " + e.getMessage(),
                        Toast.LENGTH_LONG).show());
            }
        });
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onResume() {
        super.onResume();
        glView.onResume();
        if (orientationListener.canDetectOrientation()) orientationListener.enable();
        snapLoop = true;
        main.removeCallbacks(snapTask);
        main.postDelayed(snapTask, 1200);
    }

    @Override
    protected void onPause() {
        orientationListener.disable();
        snapLoop = false;
        main.removeCallbacks(snapTask);
        if (recording != null) recording.stop();
        if (provider != null) provider.unbindAll();
        camera = null;
        glView.onPause();
        renderer.release();
        surfaceTexture = null;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (transformer != null) transformer.cancel();
        worker.shutdown();
        lutWorker.shutdown();
        simplePanel.release();
    }
}
