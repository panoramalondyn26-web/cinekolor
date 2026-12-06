package pl.cinekolor;

import java.util.ArrayList;
import java.util.List;

/**
 * All colour settings of one grade plus the colour maths.
 * Pure Java (no Android classes) so it can be tested on a computer.
 *
 * Order (like a colourist: balance first, look after):
 *   1. picked colours (PRO)
 *   2. AUTO balance (neutral white balance + sensible brightness)
 *   3. the LOOK: colour match from a film still, user LUT, sliders, wheels and the
 *      film engine (print-film tone curve, colour density, skin protection),
 *      mixed with the picture by {@link #strength}
 *   4. simple knobs: brightness and warmth
 * All of that is baked into one 3D LUT. Grain and halation are separate image effects.
 */
public class Grade implements java.io.Serializable {

    /** One colour picked with a finger on the picture. */
    public static class Pick implements java.io.Serializable {
        public float hue;
        public float nx, ny;
        public int color;
        public float dHue, dSat, dLum;

        public Pick copy() {
            Pick p = new Pick();
            p.hue = hue; p.nx = nx; p.ny = ny; p.color = color;
            p.dHue = dHue; p.dSat = dSat; p.dLum = dLum;
            return p;
        }
    }

    // ---- look (set by presets, editable in PRO), mostly -1..1
    public float exposure, contrast, shadows, highlights;
    public float temperature, tint, saturation;
    public final float[] wheelHue = new float[3];
    public final float[] wheelAmt = new float[3];
    /** film engine: 0 = clean digital, 1 = full print-film response */
    public float film;
    /** lifts the blacks towards grey (matte / faded film), 0..1 */
    public float fade;
    /** how strongly skin keeps its natural colour, 0..1 */
    public float skinProtect;
    public float halation, halationSize = 0.5f;

    // colour match from a film still: Lab {meanL, meanA, meanB, sdL, sdA, sdB}
    public float[] matchSrc, matchRef;
    public float matchAmount = 1f;

    // ---- AUTO balance (Lab offsets), not reset by presets
    public boolean autoBalance;
    public float balL, balA, balB;

    // ---- simple layer (not reset by presets)
    public float strength = 1f;
    public float userWarmth, userBrightness;
    public float grain;

    public final List<Pick> picks = new ArrayList<>();

    public float[] userLut;
    public int userLutSize;
    public String userLutName;
    public float userLutStrength = 1f;

    public Grade copy() {
        Grade g = new Grade();
        g.exposure = exposure; g.contrast = contrast; g.shadows = shadows; g.highlights = highlights;
        g.temperature = temperature; g.tint = tint; g.saturation = saturation;
        System.arraycopy(wheelHue, 0, g.wheelHue, 0, 3);
        System.arraycopy(wheelAmt, 0, g.wheelAmt, 0, 3);
        g.film = film; g.fade = fade; g.skinProtect = skinProtect;
        g.halation = halation; g.halationSize = halationSize;
        g.matchSrc = matchSrc == null ? null : matchSrc.clone();
        g.matchRef = matchRef == null ? null : matchRef.clone();
        g.matchAmount = matchAmount;
        g.autoBalance = autoBalance; g.balL = balL; g.balA = balA; g.balB = balB;
        g.strength = strength; g.userWarmth = userWarmth; g.userBrightness = userBrightness; g.grain = grain;
        for (Pick p : picks) g.picks.add(p.copy());
        g.userLut = userLut; g.userLutSize = userLutSize; g.userLutName = userLutName;
        g.userLutStrength = userLutStrength;
        return g;
    }

    /** Resets the look (keeps picks, user LUT, AUTO balance and the simple knobs). */
    public void resetLook() {
        exposure = contrast = shadows = highlights = 0;
        temperature = tint = saturation = 0;
        for (int i = 0; i < 3; i++) { wheelHue[i] = 0; wheelAmt[i] = 0; }
        film = 0; fade = 0; skinProtect = 0;
        halation = 0; halationSize = 0.5f;
        matchSrc = null; matchRef = null; matchAmount = 1f;
    }

    /** Sets the AUTO balance from the Lab statistics of the current picture. */
    public void setAutoBalanceFrom(float[] stats) {
        // grey-world: pull the average colour most of the way to neutral
        balA = -stats[1] * 0.7f;
        balB = -stats[2] * 0.7f;
        // brightness: bring the average towards a pleasant middle, gently
        balL = Math.max(-12f, Math.min(12f, (48f - stats[0]) * 0.45f));
    }

    // ------------------------------------------------------------------ helpers

    static float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    static float luma(float r, float g, float b) { return 0.2126f * r + 0.7152f * g + 0.0722f * b; }

    static float smoothstep(float e0, float e1, float x) {
        float t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3 - 2 * t);
    }

    static void rgbToHsv(float r, float g, float b, float[] out) {
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h = 0;
        if (d > 1e-6f) {
            if (max == r) h = 60f * (((g - b) / d) % 6f);
            else if (max == g) h = 60f * (((b - r) / d) + 2f);
            else h = 60f * (((r - g) / d) + 4f);
        }
        if (h < 0) h += 360f;
        out[0] = h;
        out[1] = max <= 1e-6f ? 0 : d / max;
        out[2] = max;
    }

    static void hsvToRgb(float h, float s, float v, float[] out) {
        h = ((h % 360f) + 360f) % 360f;
        float c = v * s;
        float x = c * (1 - Math.abs((h / 60f) % 2f - 1));
        float m = v - c;
        float r, g, b;
        if (h < 60) { r = c; g = x; b = 0; }
        else if (h < 120) { r = x; g = c; b = 0; }
        else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; }
        else if (h < 300) { r = x; g = 0; b = c; }
        else { r = c; g = 0; b = x; }
        out[0] = r + m; out[1] = g + m; out[2] = b + m;
    }

    static void tintVector(float hue, float[] out) {
        hsvToRgb(hue, 1f, 1f, out);
        float l = luma(out[0], out[1], out[2]);
        out[0] -= l; out[1] -= l; out[2] -= l;
    }

    private static float sCurve(float x, float k) {
        x = clamp01(x);
        if (x < 0.5f) return 0.5f * (float) Math.pow(2 * x, k);
        return 1f - 0.5f * (float) Math.pow(2 * (1 - x), k);
    }

    // print-film tone curve: soft toe, rich mids, white is bent (rolled off), not clipped
    private static final float PK = 3.5f, PP = 0.55f;
    private static final float PS0 = (float) (1.0 / (1.0 + Math.exp(PK * PP)));
    private static final float PS1 = (float) (1.0 / (1.0 + Math.exp(-PK * (1 - PP))));

    static float printCurve(float x) {
        x = clamp01(x);
        float s = (float) (1.0 / (1.0 + Math.exp(-PK * (x - PP))));
        return 0.015f + 0.925f * (s - PS0) / (PS1 - PS0);
    }

    // ---- sRGB <-> CIE Lab (D65)
    private static float toLin(float c) {
        return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4f);
    }

    private static float toSrgb(float c) {
        if (c <= 0) return 0;
        return c <= 0.0031308f ? c * 12.92f : 1.055f * (float) Math.pow(c, 1 / 2.4) - 0.055f;
    }

    private static float labF(float t) {
        return t > 0.008856f ? (float) Math.cbrt(t) : 7.787f * t + 16f / 116f;
    }

    private static float labFi(float t) {
        float t3 = t * t * t;
        return t3 > 0.008856f ? t3 : (t - 16f / 116f) / 7.787f;
    }

    static void rgbToLab(float r, float g, float b, float[] out) {
        float R = toLin(clamp01(r)), G = toLin(clamp01(g)), B = toLin(clamp01(b));
        float X = (0.4124f * R + 0.3576f * G + 0.1805f * B) / 0.95047f;
        float Y = 0.2126f * R + 0.7152f * G + 0.0722f * B;
        float Z = (0.0193f * R + 0.1192f * G + 0.9505f * B) / 1.08883f;
        float fx = labF(X), fy = labF(Y), fz = labF(Z);
        out[0] = 116f * fy - 16f;
        out[1] = 500f * (fx - fy);
        out[2] = 200f * (fy - fz);
    }

    static void labToRgb(float L, float a, float bb, float[] out) {
        float fy = (L + 16f) / 116f, fx = fy + a / 500f, fz = fy - bb / 200f;
        float X = labFi(fx) * 0.95047f, Y = labFi(fy), Z = labFi(fz) * 1.08883f;
        float R = 3.2406f * X - 1.5372f * Y - 0.4986f * Z;
        float G = -0.9689f * X + 1.8758f * Y + 0.0415f * Z;
        float B = 0.0557f * X - 0.2040f * Y + 1.0570f * Z;
        out[0] = clamp01(toSrgb(R)); out[1] = clamp01(toSrgb(G)); out[2] = clamp01(toSrgb(B));
    }

    /** Lab mean and spread of a picture: {meanL, meanA, meanB, sdL, sdA, sdB}. */
    public static float[] labStats(int[] px) {
        int step = Math.max(1, px.length / 40000);
        double[] sum = new double[3], sq = new double[3];
        float[] lab = new float[3];
        int n = 0;
        for (int i = 0; i < px.length; i += step) {
            int p = px[i];
            rgbToLab(((p >> 16) & 255) / 255f, ((p >> 8) & 255) / 255f, (p & 255) / 255f, lab);
            for (int c = 0; c < 3; c++) { sum[c] += lab[c]; sq[c] += lab[c] * lab[c]; }
            n++;
        }
        float[] st = new float[6];
        for (int c = 0; c < 3; c++) {
            double m = sum[c] / Math.max(1, n);
            st[c] = (float) m;
            st[c + 3] = (float) Math.sqrt(Math.max(1e-4, sq[c] / Math.max(1, n) - m * m));
        }
        return st;
    }

    // ------------------------------------------------------------------ pipeline

    private void applyPicks(float[] c, float[] tmp) {
        if (picks.isEmpty()) return;
        rgbToHsv(c[0], c[1], c[2], tmp);
        float h = tmp[0], s = tmp[1], v = tmp[2];
        float satGate = smoothstep(0.06f, 0.22f, s) * smoothstep(0.03f, 0.12f, v);
        if (satGate <= 0) return;
        float dh = 0, sMul = 1, vMul = 1;
        for (Pick p : picks) {
            float d = Math.abs(h - p.hue);
            if (d > 180) d = 360 - d;
            final float W = 38f;
            if (d >= W) continue;
            float w = 0.5f * (1f + (float) Math.cos(Math.PI * d / W)) * satGate;
            dh += p.dHue * 60f * w;
            sMul *= 1f + p.dSat * w;
            vMul *= 1f + p.dLum * 0.55f * w;
        }
        if (dh != 0 || sMul != 1 || vMul != 1) {
            hsvToRgb(h + dh, clamp01(s * sMul), clamp01(v * vMul), tmp);
            c[0] = tmp[0]; c[1] = tmp[1]; c[2] = tmp[2];
        }
    }

    private void applyBalance(float[] c, float[] tmp) {
        if (!autoBalance || (balL == 0 && balA == 0 && balB == 0)) return;
        rgbToLab(c[0], c[1], c[2], tmp);
        float L = tmp[0];
        // brightness offset fades out at black and white so nothing clips
        float w = (float) Math.sin(Math.PI * clamp01(L / 100f));
        // colour offset is weaker in deep shadows and bright whites
        float cw = 0.35f + 0.65f * w;
        labToRgb(L + balL * w, tmp[1] + balA * cw, tmp[2] + balB * cw, tmp);
        c[0] = tmp[0]; c[1] = tmp[1]; c[2] = tmp[2];
    }

    private void applyLook(float[] c, float[] tmp, float[][] wheelVecs) {
        float r = c[0], g = c[1], b = c[2];
        rgbToHsv(r, g, b, tmp);
        final float h0 = tmp[0], s0 = tmp[1];

        if (matchSrc != null && matchRef != null && matchAmount > 0) {
            rgbToLab(r, g, b, tmp);
            float L = tmp[0], A = tmp[1], B = tmp[2];
            float kL = Math.max(0.6f, Math.min(1.6f, matchRef[3] / matchSrc[3]));
            float kA = Math.max(0.4f, Math.min(2.5f, matchRef[4] / matchSrc[4]));
            float kB = Math.max(0.4f, Math.min(2.5f, matchRef[5] / matchSrc[5]));
            float L2 = (L - matchSrc[0]) * kL + matchRef[0];
            float A2 = (A - matchSrc[1]) * kA + matchRef[1];
            float B2 = (B - matchSrc[2]) * kB + matchRef[2];
            L2 = L + (L2 - L) * 0.6f;
            float m = matchAmount;
            labToRgb(L + (L2 - L) * m, A + (A2 - A) * m, B + (B2 - B) * m, tmp);
            r = tmp[0]; g = tmp[1]; b = tmp[2];
        }

        if (userLut != null && userLutStrength > 0) {
            sample(userLut, userLutSize, clamp01(r), clamp01(g), clamp01(b), tmp);
            float k = userLutStrength;
            r += (tmp[0] - r) * k; g += (tmp[1] - g) * k; b += (tmp[2] - b) * k;
        }

        if (exposure != 0) {
            float e = (float) Math.pow(2, exposure * 1.5f);
            r *= e; g *= e; b *= e;
        }
        if (temperature != 0) {
            r *= 1f + 0.16f * temperature;
            b *= 1f - 0.16f * temperature;
            g *= 1f + 0.03f * temperature;
        }
        if (tint != 0) g *= 1f - 0.12f * tint;

        float l = clamp01(luma(r, g, b));
        if (shadows != 0) {
            float d = shadows * 0.28f * (1 - l) * (1 - l);
            r += d; g += d; b += d;
        }
        if (highlights != 0) {
            float d = highlights * 0.28f * l * l;
            r += d; g += d; b += d;
        }

        l = clamp01(luma(r, g, b));
        float[] ws = {(1 - l) * (1 - l), 4 * l * (1 - l), l * l};
        for (int i = 0; i < 3; i++) {
            float a = wheelAmt[i];
            if (a <= 0) continue;
            float k = a * 0.30f * ws[i];
            r += wheelVecs[i][0] * k; g += wheelVecs[i][1] * k; b += wheelVecs[i][2] * k;
        }

        if (contrast != 0) {
            float k = 1f + contrast * (contrast > 0 ? 1.0f : 0.6f);
            r = sCurve(r, k); g = sCurve(g, k); b = sCurve(b, k);
        }

        if (film > 0) {
            r += (printCurve(r) - r) * film;
            g += (printCurve(g) - g) * film;
            b += (printCurve(b) - b) * film;
        }

        if (saturation != 0) {
            float ll = luma(r, g, b);
            float k = 1f + saturation;
            r = ll + (r - ll) * k; g = ll + (g - ll) * k; b = ll + (b - ll) * k;
        }

        if (film > 0) {
            float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
            float chroma = clamp01(mx - mn);
            float k = 1f - 0.28f * film * chroma;
            r *= k; g *= k; b *= k;
        }

        if (fade > 0) {
            float lift = 0.09f * fade;
            r = lift + r * (1 - lift); g = lift + g * (1 - lift); b = lift + b * (1 - lift);
        }

        if (skinProtect > 0) {
            float sw = 1f - Math.min(1f, Math.abs(h0 - 25f) / 28f);
            sw *= smoothstep(0.10f, 0.25f, s0) * (1f - smoothstep(0.70f, 0.90f, s0));
            sw *= skinProtect;
            if (sw > 0.001f) {
                rgbToHsv(clamp01(r), clamp01(g), clamp01(b), tmp);
                float dh = h0 - tmp[0];
                if (dh > 180) dh -= 360;
                if (dh < -180) dh += 360;
                // keep the hue natural and stop skin getting over-saturated
                float s = Math.min(tmp[1], Math.max(s0 * 1.1f, 0.15f) + (1 - sw) * 0.5f);
                hsvToRgb(tmp[0] + dh * 0.75f * sw, tmp[1] + (s - tmp[1]) * sw, tmp[2], tmp);
                r = tmp[0]; g = tmp[1]; b = tmp[2];
            }
        }
        c[0] = clamp01(r); c[1] = clamp01(g); c[2] = clamp01(b);
    }

    private void applyUser(float[] c) {
        float r = c[0], g = c[1], b = c[2];
        if (userBrightness != 0) {
            float k = userBrightness * 0.6f;
            r = gammaLift(r, k); g = gammaLift(g, k); b = gammaLift(b, k);
        }
        if (userWarmth != 0) {
            r *= 1f + 0.13f * userWarmth;
            b *= 1f - 0.13f * userWarmth;
        }
        c[0] = clamp01(r); c[1] = clamp01(g); c[2] = clamp01(b);
    }

    private static float gammaLift(float x, float k) {
        return (float) Math.pow(clamp01(x), Math.pow(2, -k));
    }

    private float[][] wheelVectors() {
        float[][] v = new float[3][3];
        for (int i = 0; i < 3; i++) tintVector(wheelHue[i], v[i]);
        return v;
    }

    /** Full colour pipeline for one colour (r,g,b in 0..1), in place. */
    public void process(float[] c, float[] tmp, float[][] wv) {
        applyPicks(c, tmp);
        applyBalance(c, tmp);
        float br = c[0], bg = c[1], bb = c[2];
        if (strength > 0.001f) {
            applyLook(c, tmp, wv);
            float k = strength;
            c[0] = br + (c[0] - br) * k;
            c[1] = bg + (c[1] - bg) * k;
            c[2] = bb + (c[2] - bb) * k;
        }
        applyUser(c);
    }

    public float[] buildLut(int n) {
        float[] lut = new float[n * n * n * 3];
        float[] c = new float[3], tmp = new float[3];
        float[][] wv = wheelVectors();
        int i = 0;
        for (int ri = 0; ri < n; ri++)
            for (int gi = 0; gi < n; gi++)
                for (int bi = 0; bi < n; bi++) {
                    c[0] = ri / (float) (n - 1);
                    c[1] = gi / (float) (n - 1);
                    c[2] = bi / (float) (n - 1);
                    process(c, tmp, wv);
                    lut[i++] = c[0]; lut[i++] = c[1]; lut[i++] = c[2];
                }
        return lut;
    }

    /** Halation actually used (follows the look strength). */
    public float effectiveHalation() { return halation * strength; }

    public static int[][][] toMedia3Cube(float[] lut, int n) {
        int[][][] cube = new int[n][n][n];
        int i = 0;
        for (int r = 0; r < n; r++)
            for (int g = 0; g < n; g++)
                for (int b = 0; b < n; b++) {
                    int R = Math.round(lut[i++] * 255f);
                    int G = Math.round(lut[i++] * 255f);
                    int B = Math.round(lut[i++] * 255f);
                    cube[r][g][b] = 0xFF000000 | (R << 16) | (G << 8) | B;
                }
        return cube;
    }

    public static void sample(float[] lut, int n, float r, float g, float b, float[] out) {
        float fr = r * (n - 1), fg = g * (n - 1), fb = b * (n - 1);
        int r0 = Math.min((int) fr, n - 2), g0 = Math.min((int) fg, n - 2), b0 = Math.min((int) fb, n - 2);
        float dr = fr - r0, dg = fg - g0, db = fb - b0;
        int nn = n * n;
        for (int ch = 0; ch < 3; ch++) {
            int i000 = ((r0 * nn) + g0 * n + b0) * 3 + ch;
            int i001 = i000 + 3;
            int i010 = i000 + n * 3;
            int i011 = i010 + 3;
            int i100 = i000 + nn * 3;
            int i101 = i100 + 3;
            int i110 = i100 + n * 3;
            int i111 = i110 + 3;
            float c00 = lut[i000] + (lut[i001] - lut[i000]) * db;
            float c01 = lut[i010] + (lut[i011] - lut[i010]) * db;
            float c10 = lut[i100] + (lut[i101] - lut[i100]) * db;
            float c11 = lut[i110] + (lut[i111] - lut[i110]) * db;
            float c0 = c00 + (c01 - c00) * dg;
            float c1 = c10 + (c11 - c10) * dg;
            out[ch] = c0 + (c1 - c0) * dr;
        }
    }

    public static void applyLut(int[] src, int[] dst, float[] lut, int n) {
        float[] o = new float[3];
        final float inv = 1f / 255f;
        for (int i = 0; i < src.length; i++) {
            int p = src[i];
            sample(lut, n, ((p >> 16) & 255) * inv, ((p >> 8) & 255) * inv, (p & 255) * inv, o);
            dst[i] = (p & 0xFF000000)
                    | (Math.round(o[0] * 255f) << 16)
                    | (Math.round(o[1] * 255f) << 8)
                    | Math.round(o[2] * 255f);
        }
    }

    /** Film grain for pictures (video and camera use the GPU version). */
    public static void applyGrain(int[] px, int w, int h, float amount, long seed) {
        if (amount <= 0.001f) return;
        int block = Math.max(1, Math.round(Math.min(w, h) / 1100f));
        java.util.Random rnd = new java.util.Random(seed);
        int bw = (w + block - 1) / block, bh = (h + block - 1) / block;
        float[] noise = new float[bw * bh];
        for (int i = 0; i < noise.length; i++) noise[i] = (float) rnd.nextGaussian();
        float amp = amount * GRAIN_AMP;
        for (int y = 0; y < h; y++) {
            int row = (y / block) * bw;
            for (int x = 0; x < w; x++) {
                int i = y * w + x, p = px[i];
                float r = ((p >> 16) & 255) / 255f, g = ((p >> 8) & 255) / 255f, b = (p & 255) / 255f;
                float l = luma(r, g, b);
                float n = noise[row + x / block] * amp * (0.35f + 2.6f * l * (1 - l));
                px[i] = (p & 0xFF000000)
                        | (Math.round(clamp01(r + n) * 255f) << 16)
                        | (Math.round(clamp01(g + n) * 255f) << 8)
                        | Math.round(clamp01(b + n) * 255f);
            }
        }
    }

    /** grain strength, shared with the GPU versions */
    public static final float GRAIN_AMP = 0.075f;

    public static float[] parseCube(java.io.BufferedReader in, int[] sizeOut) throws java.io.IOException {
        int n = 0;
        float[] raw = null;
        int count = 0;
        float dMin = 0, dMax = 1;
        String line;
        while ((line = in.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String up = line.toUpperCase(java.util.Locale.ROOT);
            if (up.startsWith("TITLE")) continue;
            if (up.startsWith("LUT_1D_SIZE")) throw new java.io.IOException("Plik 1D LUT nie jest obsługiwany");
            if (up.startsWith("LUT_3D_SIZE")) {
                n = Integer.parseInt(line.split("\\s+")[1]);
                if (n < 2 || n > 129) throw new java.io.IOException("Zły rozmiar LUT: " + n);
                raw = new float[n * n * n * 3];
                continue;
            }
            if (up.startsWith("DOMAIN_MIN")) { dMin = Float.parseFloat(line.split("\\s+")[1]); continue; }
            if (up.startsWith("DOMAIN_MAX")) { dMax = Float.parseFloat(line.split("\\s+")[1]); continue; }
            char ch = line.charAt(0);
            if (!(Character.isDigit(ch) || ch == '-' || ch == '.')) continue;
            if (raw == null) throw new java.io.IOException("Brak LUT_3D_SIZE");
            String[] p = line.split("\\s+");
            if (p.length < 3 || count >= n * n * n) continue;
            float range = dMax - dMin;
            if (range == 0) range = 1;
            raw[count * 3] = (Float.parseFloat(p[0]) - dMin) / range;
            raw[count * 3 + 1] = (Float.parseFloat(p[1]) - dMin) / range;
            raw[count * 3 + 2] = (Float.parseFloat(p[2]) - dMin) / range;
            count++;
        }
        if (raw == null || count < n * n * n) throw new java.io.IOException("Niepełny plik LUT");
        float[] lut = new float[raw.length];
        for (int b = 0; b < n; b++)
            for (int g = 0; g < n; g++)
                for (int r = 0; r < n; r++) {
                    int src = (r + g * n + b * n * n) * 3;
                    int dst = ((r * n + g) * n + b) * 3;
                    lut[dst] = clamp01(raw[src]);
                    lut[dst + 1] = clamp01(raw[src + 1]);
                    lut[dst + 2] = clamp01(raw[src + 2]);
                }
        sizeOut[0] = n;
        return lut;
    }
}
