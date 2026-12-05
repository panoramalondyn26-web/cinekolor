package pl.cinekolor;

import java.util.ArrayList;
import java.util.List;

/**
 * All colour settings of one grade plus the colour maths.
 * Pure Java (no Android classes) so it can be tested on a computer.
 * The whole grade is baked into one 3D LUT, used both for the photo preview
 * and for video (Media3 SingleColorLut), so photo and video look the same.
 */
public class Grade implements java.io.Serializable {

    /** One colour picked with a finger on the picture. */
    public static class Pick implements java.io.Serializable {
        public float hue;          // 0..360, colour that was tapped
        public float nx, ny;       // where it was tapped (0..1 of the picture)
        public int color;          // tapped colour (ARGB) for the chip
        public float dHue;         // -1..1  -> shift the colour by up to +-60 degrees
        public float dSat;         // -1..1  -> less / more colourful
        public float dLum;         // -1..1  -> darker / brighter

        public Pick copy() {
            Pick p = new Pick();
            p.hue = hue; p.nx = nx; p.ny = ny; p.color = color;
            p.dHue = dHue; p.dSat = dSat; p.dLum = dLum;
            return p;
        }
    }

    // sliders, all -1..1, 0 = no change
    public float exposure, contrast, shadows, highlights;
    public float temperature, tint, saturation;

    // halation (film glow around bright parts), 0..1; applied as a separate image effect
    public float halation, halationSize = 0.5f;

    // colour wheels: 0 = shadows, 1 = midtones, 2 = highlights
    public final float[] wheelHue = new float[3];   // 0..360
    public final float[] wheelAmt = new float[3];   // 0..1

    public final List<Pick> picks = new ArrayList<>();

    // optional user LUT (.cube), stored in our layout: index ((r*n)+g)*n+b, 3 floats
    public float[] userLut;
    public int userLutSize;
    public String userLutName;
    public float userLutStrength = 1f;

    public Grade copy() {
        Grade g = new Grade();
        g.exposure = exposure; g.contrast = contrast; g.shadows = shadows; g.highlights = highlights;
        g.temperature = temperature; g.tint = tint; g.saturation = saturation;
        g.halation = halation; g.halationSize = halationSize;
        System.arraycopy(wheelHue, 0, g.wheelHue, 0, 3);
        System.arraycopy(wheelAmt, 0, g.wheelAmt, 0, 3);
        for (Pick p : picks) g.picks.add(p.copy());
        g.userLut = userLut; g.userLutSize = userLutSize; g.userLutName = userLutName;
        g.userLutStrength = userLutStrength;
        return g;
    }

    /** Resets the look (sliders + wheels) but keeps picked colours and the user LUT. */
    public void resetLook() {
        exposure = contrast = shadows = highlights = 0;
        temperature = tint = saturation = 0;
        halation = 0; halationSize = 0.5f;
        for (int i = 0; i < 3; i++) { wheelHue[i] = 0; wheelAmt[i] = 0; }
    }

    // ------------------------------------------------------------------ maths

    private static float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    private static float luma(float r, float g, float b) { return 0.2126f * r + 0.7152f * g + 0.0722f * b; }

    private static float smoothstep(float e0, float e1, float x) {
        float t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3 - 2 * t);
    }

    /** rgb (0..1) -> hsv in out[0]=h(0..360) out[1]=s out[2]=v */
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

    /** Pure, fully saturated colour for a hue, made neutral in brightness (sums to ~0 luma). */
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

    /** Applies the full grade to one colour (c = r,g,b in 0..1), in place. */
    public void process(float[] c, float[] tmp, float[][] wheelVecs) {
        float r = c[0], g = c[1], b = c[2];

        // 1. picked colours (done first, on the original colour, so the tap matches)
        if (!picks.isEmpty()) {
            rgbToHsv(r, g, b, tmp);
            float h = tmp[0], s = tmp[1], v = tmp[2];
            float dh = 0, sMul = 1, vMul = 1;
            float satGate = smoothstep(0.06f, 0.22f, s) * smoothstep(0.03f, 0.12f, v);
            if (satGate > 0) {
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
                    r = tmp[0]; g = tmp[1]; b = tmp[2];
                }
            }
        }

        // 2. user LUT (.cube)
        if (userLut != null && userLutStrength > 0) {
            sample(userLut, userLutSize, clamp01(r), clamp01(g), clamp01(b), tmp);
            float k = userLutStrength;
            r += (tmp[0] - r) * k; g += (tmp[1] - g) * k; b += (tmp[2] - b) * k;
        }

        // 3. exposure
        if (exposure != 0) {
            float e = (float) Math.pow(2, exposure * 1.5f);
            r *= e; g *= e; b *= e;
        }

        // 4. white balance
        if (temperature != 0) {
            r *= 1f + 0.16f * temperature;
            b *= 1f - 0.16f * temperature;
            g *= 1f + 0.03f * temperature;
        }
        if (tint != 0) {
            g *= 1f - 0.12f * tint; // + = magenta, - = green
        }

        // 5. shadows / highlights (brightness of dark and bright parts)
        float l = clamp01(luma(r, g, b));
        if (shadows != 0) {
            float d = shadows * 0.28f * (1 - l) * (1 - l);
            r += d; g += d; b += d;
        }
        if (highlights != 0) {
            float d = highlights * 0.28f * l * l;
            r += d; g += d; b += d;
        }

        // 6. colour wheels
        l = clamp01(luma(r, g, b));
        float ws = (1 - l) * (1 - l);
        float wm = 4 * l * (1 - l);
        float wh = l * l;
        float[] wsAll = {ws, wm, wh};
        for (int i = 0; i < 3; i++) {
            float a = wheelAmt[i];
            if (a <= 0) continue;
            float k = a * 0.30f * wsAll[i];
            r += wheelVecs[i][0] * k;
            g += wheelVecs[i][1] * k;
            b += wheelVecs[i][2] * k;
        }

        // 7. contrast (S-curve keeps black and white in place)
        if (contrast != 0) {
            float k = 1f + contrast * (contrast > 0 ? 1.0f : 0.6f);
            r = sCurve(r, k); g = sCurve(g, k); b = sCurve(b, k);
        }

        // 8. saturation
        if (saturation != 0) {
            float ll = luma(r, g, b);
            float k = 1f + saturation;
            r = ll + (r - ll) * k; g = ll + (g - ll) * k; b = ll + (b - ll) * k;
        }

        c[0] = clamp01(r); c[1] = clamp01(g); c[2] = clamp01(b);
    }

    private float[][] wheelVectors() {
        float[][] v = new float[3][3];
        for (int i = 0; i < 3; i++) tintVector(wheelHue[i], v[i]);
        return v;
    }

    /** Builds an n*n*n LUT, layout ((r*n)+g)*n+b, 3 floats each. */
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

    /** Same LUT as int[r][g][b] ARGB, the format Media3 SingleColorLut.createFromCube wants. */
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

    /** Trilinear lookup into a LUT with our layout. */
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

    /** Applies a LUT to ARGB pixels (src and dst may be the same array). */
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

    /**
     * Parses a .cube file (LUT_3D_SIZE). Returns float[] in our layout, sets size in sizeOut[0].
     * In .cube files red changes fastest.
     */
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
        // reorder: file index = r + g*n + b*n*n  ->  ours = (r*n + g)*n + b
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
