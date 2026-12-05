package pl.cinekolor;

/**
 * Halation: the red-orange glow that film gets around bright parts.
 * Pure Java version for photos and the still preview.
 * Video uses the same idea in a GPU shader (HalationEffect).
 */
public final class Halation {

    public static final float THRESHOLD = 0.50f;
    public static final float THRESHOLD_HI = 0.95f;
    /** overall strength multiplier, shared with the GPU versions */
    public static final float GAIN = 3.2f;
    public static final float[] COLOR = {1.0f, 0.30f, 0.10f};

    private Halation() {}

    /** Glow radius in pixels for a picture whose shorter side is minSide. */
    public static float radiusPx(int minSide, float size) {
        return minSide * (0.010f + 0.050f * size);
    }

    public static void apply(int[] px, int w, int h, float amount, float size) {
        if (amount <= 0.001f || w < 4 || h < 4) return;
        int minSide = Math.min(w, h);
        int ds = Math.max(1, Math.round(minSide / 300f));
        int sw = (w + ds - 1) / ds, sh = (h + ds - 1) / ds;

        // 1. bright parts, downscaled
        float[] map = new float[sw * sh];
        float[] cnt = new float[sw * sh];
        for (int y = 0; y < h; y++) {
            int sy = y / ds;
            for (int x = 0; x < w; x++) {
                int p = px[y * w + x];
                float l = (0.2126f * ((p >> 16) & 255) + 0.7152f * ((p >> 8) & 255) + 0.0722f * (p & 255)) / 255f;
                float t = (l - THRESHOLD) / (THRESHOLD_HI - THRESHOLD);
                if (t < 0) t = 0; else if (t > 1) t = 1;
                int i = sy * sw + x / ds;
                map[i] += t * t * (3 - 2 * t);
                cnt[i] += 1;
            }
        }
        for (int i = 0; i < map.length; i++) if (cnt[i] > 0) map[i] /= cnt[i];

        // 2. blur (3 box passes ~ gaussian)
        int r = Math.max(1, Math.round(radiusPx(minSide, size) / ds / 1.7f));
        float[] tmp = new float[map.length];
        for (int pass = 0; pass < 3; pass++) {
            boxH(map, tmp, sw, sh, r);
            boxV(tmp, map, sw, sh, r);
        }

        // 3. add the coloured glow (screen blend)
        float k = amount * GAIN;
        for (int y = 0; y < h; y++) {
            float fy = (y + 0.5f) / ds - 0.5f;
            int y0 = Math.max(0, Math.min(sh - 1, (int) Math.floor(fy)));
            int y1 = Math.min(sh - 1, y0 + 1);
            float dy = Math.max(0, Math.min(1, fy - y0));
            for (int x = 0; x < w; x++) {
                float fx = (x + 0.5f) / ds - 0.5f;
                int x0 = Math.max(0, Math.min(sw - 1, (int) Math.floor(fx)));
                int x1 = Math.min(sw - 1, x0 + 1);
                float dx = Math.max(0, Math.min(1, fx - x0));
                float a = map[y0 * sw + x0] + (map[y0 * sw + x1] - map[y0 * sw + x0]) * dx;
                float b = map[y1 * sw + x0] + (map[y1 * sw + x1] - map[y1 * sw + x0]) * dx;
                float g = (a + (b - a) * dy) * k;
                if (g <= 0.002f) continue;
                int i = y * w + x;
                int p = px[i];
                int R = screen((p >> 16) & 255, g * COLOR[0]);
                int G = screen((p >> 8) & 255, g * COLOR[1]);
                int B = screen(p & 255, g * COLOR[2]);
                px[i] = (p & 0xFF000000) | (R << 16) | (G << 8) | B;
            }
        }
    }

    private static int screen(int c, float add) {
        if (add > 1) add = 1;
        float v = c / 255f;
        v = v + (1 - v) * add;
        return Math.min(255, Math.round(v * 255f));
    }

    private static void boxH(float[] in, float[] out, int w, int h, int r) {
        float inv = 1f / (2 * r + 1);
        for (int y = 0; y < h; y++) {
            int row = y * w;
            float sum = 0;
            for (int i = -r; i <= r; i++) sum += in[row + clampI(i, w)];
            for (int x = 0; x < w; x++) {
                out[row + x] = sum * inv;
                sum += in[row + clampI(x + r + 1, w)] - in[row + clampI(x - r, w)];
            }
        }
    }

    private static void boxV(float[] in, float[] out, int w, int h, int r) {
        float inv = 1f / (2 * r + 1);
        for (int x = 0; x < w; x++) {
            float sum = 0;
            for (int i = -r; i <= r; i++) sum += in[clampI(i, h) * w + x];
            for (int y = 0; y < h; y++) {
                out[y * w + x] = sum * inv;
                sum += in[clampI(y + r + 1, h) * w + x] - in[clampI(y - r, h) * w + x];
            }
        }
    }

    private static int clampI(int v, int n) { return v < 0 ? 0 : (v >= n ? n - 1 : v); }
}
