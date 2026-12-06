package pl.cinekolor;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.SingleColorLut;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

/** Saves a photo or video with a grade baked in, into the gallery (folder CineKolor). */
@UnstableApi
public final class MediaSaver {

    public interface Done { void done(boolean ok, String message); }
    public interface Progress { void progress(int percent); }

    private static final int LUT_N = 33;

    private MediaSaver() {}

    static String fileName(String ext) {
        return "CineKolor_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ext;
    }

    static List<Effect> videoEffects(Grade g) {
        List<Effect> list = new ArrayList<>();
        list.add(SingleColorLut.createFromCube(Grade.toMedia3Cube(g.buildLut(LUT_N), LUT_N)));
        if (g.effectiveHalation() > 0.001f || g.grain > 0.001f)
            list.add(new HalationEffect(g.effectiveHalation(), g.halationSize, g.grain));
        return list;
    }

    /** Runs on the worker; calls done on the main thread. */
    public static void savePhoto(Context ctx, Uri src, Grade g, ExecutorService worker, Done done) {
        Handler main = new Handler(Looper.getMainLooper());
        worker.execute(() -> {
            try {
                ImageDecoder.Source s = ImageDecoder.createSource(ctx.getContentResolver(), src);
                Bitmap bm = ImageDecoder.decodeBitmap(s, (decoder, info, x) -> {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    decoder.setMutableRequired(true);
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    int m = Math.max(w, h);
                    if (m > 4096) {
                        float k = 4096f / m;
                        decoder.setTargetSize(Math.round(w * k), Math.round(h * k));
                    }
                });
                if (bm.getConfig() != Bitmap.Config.ARGB_8888) {
                    Bitmap c = bm.copy(Bitmap.Config.ARGB_8888, true);
                    bm.recycle();
                    bm = c;
                }
                int w = bm.getWidth(), h = bm.getHeight();
                int[] px = new int[w * h];
                bm.getPixels(px, 0, w, 0, 0, w, h);
                Grade.applyLut(px, px, g.buildLut(LUT_N), LUT_N);
                Halation.apply(px, w, h, g.effectiveHalation(), g.halationSize);
                Grade.applyGrain(px, w, h, g.grain, System.nanoTime());
                bm.setPixels(px, 0, w, 0, 0, w, h);

                ContentResolver cr = ctx.getContentResolver();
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
                main.post(() -> done.done(true, "Zdjęcie zapisane w galerii (CineKolor) ✅"));
            } catch (Throwable e) {
                main.post(() -> done.done(false, "Nie udało się zapisać zdjęcia: " + e.getMessage()));
            }
        });
    }

    /** Must be called on the main thread. Returns the transformer so it can be cancelled. */
    public static Transformer saveVideo(Context ctx, Uri src, Grade g, ExecutorService worker,
                                        Progress progress, Done done) {
        Handler main = new Handler(Looper.getMainLooper());
        File outFile = new File(ctx.getCacheDir(), "eksport_" + System.currentTimeMillis() + ".mp4");
        EditedMediaItem item = new EditedMediaItem.Builder(MediaItem.fromUri(src))
                .setEffects(new Effects(new ArrayList<>(), videoEffects(g)))
                .build();
        Composition comp = new Composition.Builder(new EditedMediaItemSequence(item))
                .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                .build();
        final boolean[] finished = {false};
        Transformer t = new Transformer.Builder(ctx)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(new Transformer.Listener() {
                    @Override
                    public void onCompleted(Composition composition, ExportResult result) {
                        finished[0] = true;
                        worker.execute(() -> {
                            try {
                                copyToGallery(ctx, outFile);
                                main.post(() -> done.done(true, "Film zapisany w galerii (CineKolor) ✅"));
                            } catch (Exception e) {
                                main.post(() -> done.done(false, "Nie udało się zapisać: " + e.getMessage()));
                            }
                        });
                    }

                    @Override
                    public void onError(Composition composition, ExportResult result, ExportException e) {
                        finished[0] = true;
                        //noinspection ResultOfMethodCallIgnored
                        outFile.delete();
                        done.done(false, "Błąd zapisu filmu: " + e.getMessage());
                    }
                })
                .build();
        t.start(comp, outFile.getAbsolutePath());
        Runnable poll = new Runnable() {
            @Override public void run() {
                if (finished[0]) return;
                ProgressHolder holder = new ProgressHolder();
                if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress.progress(holder.progress);
                main.postDelayed(this, 400);
            }
        };
        main.postDelayed(poll, 400);
        return t;
    }

    private static void copyToGallery(Context ctx, File f) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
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
    }
}
