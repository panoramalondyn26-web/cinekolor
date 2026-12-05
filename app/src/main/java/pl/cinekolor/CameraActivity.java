package pl.cinekolor;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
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
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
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
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Live camera: set the colours while looking at the picture, lock them, then film or shoot. */
@UnstableApi
public class CameraActivity extends ComponentActivity {

    private static final int RED = 0xFFE5383B;

    private GLSurfaceView glView;
    private CameraRenderer renderer;
    private final Grade grade = new Grade();
    private GradePanel gradePanel;

    private boolean videoMode;
    private boolean backCamera = true;
    private boolean locked;
    private boolean saving;
    private boolean panelOpen = true;

    private SurfaceTexture surfaceTexture;
    private ProcessCameraProvider provider;
    private Camera camera;
    private ImageCapture imageCapture;
    private VideoCapture<Recorder> videoCapture;
    private Recording recording;
    private File lastRaw;
    private boolean lastRawVideo;
    private Transformer transformer;

    private TextView status, busy;
    private View shutter;
    private Button lockBtn, adjustBtn, videoBtn, photoBtn, editLastBtn, flipBtn;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService lutWorker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Executor mainExec;
    private boolean lutBusy, lutDirty;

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
        gradeChanged();
        updateUi();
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

    private Button button(String text, int color) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextSize(14);
        btn.setTextColor(Color.WHITE);
        btn.setBackground(rounded(color, 14));
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        btn.setPadding(dp(14), dp(9), dp(14), dp(9));
        return btn;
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

        // top bar
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(10), dp(12), dp(10), dp(8));
        Button close = button("✕", 0x99000000);
        close.setOnClickListener(v -> finish());
        top.addView(close);
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(15);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        status.setGravity(Gravity.CENTER);
        top.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        flipBtn = button("⟲ Kamera", 0x99000000);
        flipBtn.setOnClickListener(v -> {
            if (recording != null) return;
            backCamera = !backCamera;
            bindCamera();
        });
        top.addView(flipBtn);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // bottom sheet
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(0xD90E0E12);
        bottom.setPadding(0, dp(4), 0, dp(12));

        gradePanel = new GradePanel(this, grade, this::gradeChanged);
        bottom.addView(gradePanel);

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(dp(14), dp(8), dp(14), dp(4));
        adjustBtn = button("⚙ Ustaw", GradePanel.CARD);
        adjustBtn.setOnClickListener(v -> {
            if (locked) return;
            panelOpen = !panelOpen;
            updateUi();
        });
        controls.addView(adjustBtn, new LinearLayout.LayoutParams(dp(110), -2));
        controls.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        shutter = new View(this);
        shutter.setOnClickListener(v -> onShutter());
        controls.addView(shutter, new LinearLayout.LayoutParams(dp(76), dp(76)));
        controls.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        lockBtn = button("🔓 Zablokuj", GradePanel.CARD);
        lockBtn.setOnClickListener(v -> toggleLock());
        controls.addView(lockBtn, new LinearLayout.LayoutParams(dp(110), -2));
        bottom.addView(controls);

        LinearLayout modes = new LinearLayout(this);
        modes.setGravity(Gravity.CENTER);
        modes.setPadding(dp(14), dp(6), dp(14), 0);
        videoBtn = button("Wideo", GradePanel.CARD);
        videoBtn.setOnClickListener(v -> setMode(true));
        photoBtn = button("Zdjęcie", GradePanel.CARD);
        photoBtn.setOnClickListener(v -> setMode(false));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-2, -2);
        mlp.rightMargin = dp(8);
        modes.addView(videoBtn, mlp);
        modes.addView(photoBtn, mlp);
        editLastBtn = button("✎ Edytuj ostatnie", 0xFF3A3A44);
        editLastBtn.setVisibility(View.GONE);
        editLastBtn.setOnClickListener(v -> editLast());
        modes.addView(editLastBtn);
        bottom.addView(modes);

        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        busy = new TextView(this);
        busy.setTextColor(Color.WHITE);
        busy.setTextSize(16);
        busy.setGravity(Gravity.CENTER);
        busy.setBackground(rounded(0xCC000000, 14));
        busy.setPadding(dp(20), dp(14), dp(20), dp(14));
        busy.setVisibility(View.GONE);
        root.addView(busy, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        setContentView(root);
    }

    private void updateUi() {
        gradePanel.setVisibility(panelOpen && !locked && recording == null ? View.VISIBLE : View.GONE);
        adjustBtn.setText(panelOpen ? "⚙ Schowaj" : "⚙ Ustaw");
        adjustBtn.setAlpha(locked ? 0.35f : 1f);
        lockBtn.setText(locked ? "🔒 Odblokuj" : "🔓 Zablokuj");
        lockBtn.setBackground(rounded(locked ? GradePanel.ORANGE : GradePanel.CARD, 14));
        videoBtn.setBackground(rounded(videoMode ? GradePanel.TEAL : GradePanel.CARD, 14));
        photoBtn.setBackground(rounded(!videoMode ? GradePanel.TEAL : GradePanel.CARD, 14));
        boolean busyRec = recording != null;
        videoBtn.setEnabled(!busyRec);
        photoBtn.setEnabled(!busyRec);
        flipBtn.setAlpha(busyRec ? 0.35f : 1f);

        GradientDrawable s = new GradientDrawable();
        if (videoMode && busyRec) {
            s.setShape(GradientDrawable.RECTANGLE);
            s.setCornerRadius(dp(10));
            s.setColor(RED);
            s.setStroke(dp(5), Color.WHITE);
        } else {
            s.setShape(GradientDrawable.OVAL);
            s.setColor(videoMode ? RED : Color.WHITE);
            s.setStroke(dp(5), videoMode ? Color.WHITE : 0xFF888888);
        }
        shutter.setBackground(s);
        shutter.setAlpha(saving ? 0.4f : 1f);
        if (!busyRec) {
            status.setText(locked ? "🔒 Kolory zablokowane" : (videoMode ? "Ustaw kolory, potem 🔒" : "Ustaw kolory, potem 🔒"));
        }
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
        applyAeAwbLock(locked);
        updateUi();
        Toast.makeText(this, locked
                ? "Zablokowane: kolory, ekspozycja i balans bieli się nie zmienią"
                : "Odblokowane – możesz zmieniać ustawienia", Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ grade -> GPU

    private void gradeChanged() {
        renderer.setHalation(grade.halation, grade.halationSize);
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
        if (panelOpen && gradePanel.getTab() == GradePanel.TAB_PICK) {
            renderer.requestPick(x, y, (rgb, nx, ny) -> {
                gradePanel.addPick(rgb, nx, ny);
                gradeChanged();
            });
            return;
        }
        // otherwise: focus there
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
            videoCapture = VideoCapture.withOutput(rec);
            imageCapture = null;
            second = videoCapture;
        } else {
            imageCapture = new ImageCapture.Builder()
                    .setTargetAspectRatio(ratio)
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
        File f = new File(getCacheDir(), "nagranie_" + System.currentTimeMillis() + ".mp4");
        FileOutputOptions opts = new FileOutputOptions.Builder(f).build();
        PendingRecording pr = videoCapture.getOutput().prepareRecording(this, opts);
        if (hasAudio()) pr = pr.withAudioEnabled();
        recording = pr.start(mainExec, ev -> {
            if (ev instanceof VideoRecordEvent.Status) {
                long s = ev.getRecordingStats().getRecordedDurationNanos() / 1_000_000_000L;
                status.setText(String.format(Locale.US, "● REC %02d:%02d", s / 60, s % 60));
            } else if (ev instanceof VideoRecordEvent.Finalize) {
                recording = null;
                updateUi();
                if (f.exists() && f.length() > 0) onCaptured(f, true);
                else Toast.makeText(this, "Nagranie się nie udało", Toast.LENGTH_LONG).show();
            }
        });
        status.setText("● REC 00:00");
        updateUi();
    }

    private void takePhoto() {
        if (imageCapture == null) return;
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
        editLastBtn.setVisibility(View.VISIBLE);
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

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onResume() {
        super.onResume();
        glView.onResume();
    }

    @Override
    protected void onPause() {
        if (recording != null) {
            recording.stop();
        }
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
    }
}
