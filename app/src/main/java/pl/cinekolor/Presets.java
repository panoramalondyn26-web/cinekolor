package pl.cinekolor;

/**
 * Ready-made looks based on common cinema grading styles.
 * Each one only sets the normal sliders/wheels, so it can be tweaked after.
 */
public final class Presets {

    public static final String[] NAMES = {
            "Brak",
            "Złoty kinowy",
            "Teal & Orange",
            "Pustynia",
            "Kodak 2383",
            "Fuji Eterna",
            "Bleach bypass",
            "Technicolor",
            "Chłodny thriller",
            "Cyfrowa zieleń",
            "Noc amerykańska",
            "Neon noc",
            "Pastel",
            "Zachód słońca",
            "Vintage film",
            "Matowy film",
            "Noir",
    };

    /** Short description shown under the preset list. */
    public static final String[] INFO = {
            "Bez stylu – czysty obraz.",
            "Ciepłe, złote światło, turkusowe cienie i delikatna halacja.",
            "Styl wielkich hitów: turkusowe cienie, pomarańczowa skóra.",
            "Mocny pomarańcz piasku i turkusowe niebo, bardzo nasycony.",
            "Emulacja kinowej taśmy do kopii: ciepło, nasycenie, głębokie czernie.",
            "Taśma o niskim kontraście: miękkie cienie, stonowane kolory.",
            "Pominięte bielenie taśmy: mało koloru, twardy kontrast, srebrny połysk.",
            "Nostalgiczne, ciepłe światła i przygaszone pozostałe kolory.",
            "Zimny, stonowany, niebieskawy – napięcie i chłód.",
            "Zielonkawy, cyfrowy klimat.",
            "Dzień zamieniony w noc: ciemno, niebiesko, mało koloru.",
            "Miejska noc: róż i cyjan, dużo koloru.",
            "Jasno, miękko, pastelowo.",
            "Ciepły zachód z różowymi cieniami i halacją.",
            "Wyblakła stara taśma z ciepłymi światłami.",
            "Uniesione czernie, mało kontrastu – modny matowy wygląd.",
            "Czarno-biały, mocny kontrast.",
    };

    public static final int[][] DOTS = {
            {0xFF888888, 0xFF888888},
            {0xFFE9B44C, 0xFF2E5E5A},
            {0xFFFF8A3D, 0xFF1FB5B0},
            {0xFFFF7A1A, 0xFF13A3A8},
            {0xFFE8A05A, 0xFF3B2A1E},
            {0xFFA9B8A8, 0xFF3E4C4A},
            {0xFFB8B8B0, 0xFF2A2A2A},
            {0xFFF2C46D, 0xFF6B5B4B},
            {0xFF4A7DA8, 0xFF1C2A3A},
            {0xFF8FBF6A, 0xFF1D3B24},
            {0xFF3D5A80, 0xFF0D1626},
            {0xFFFF3FA4, 0xFF19D3E6},
            {0xFFF6CFD8, 0xFFBFE3E0},
            {0xFFFF6B35, 0xFF8E3B6A},
            {0xFFD9C08C, 0xFF5E7A55},
            {0xFFB7A99A, 0xFF4E5560},
            {0xFFEEEEEE, 0xFF222222},
    };

    private Presets() {}

    public static void apply(int i, Grade g) {
        g.resetLook();
        switch (i) {
            case 1: // Złoty kinowy
                g.temperature = 0.35f; g.contrast = 0.22f; g.saturation = 0.08f;
                g.shadows = -0.15f; g.highlights = 0.05f;
                wheel(g, 0, 205, 0.40f); wheel(g, 1, 40, 0.20f); wheel(g, 2, 38, 0.45f);
                g.halation = 0.35f;
                break;
            case 2: // Teal & Orange
                g.contrast = 0.28f; g.saturation = 0.12f; g.temperature = 0.08f;
                wheel(g, 0, 196, 0.70f); wheel(g, 1, 30, 0.12f); wheel(g, 2, 28, 0.55f);
                break;
            case 3: // Pustynia – hyper-saturated orange / teal
                g.contrast = 0.35f; g.saturation = 0.45f; g.temperature = 0.30f;
                g.shadows = -0.10f;
                wheel(g, 0, 190, 0.60f); wheel(g, 1, 28, 0.35f); wheel(g, 2, 30, 0.50f);
                break;
            case 4: // Kodak 2383 print emulation
                g.contrast = 0.32f; g.saturation = 0.18f; g.temperature = 0.18f;
                g.shadows = -0.25f; g.highlights = -0.08f;
                wheel(g, 0, 200, 0.30f); wheel(g, 1, 35, 0.15f); wheel(g, 2, 45, 0.35f);
                g.halation = 0.20f;
                break;
            case 5: // Fuji Eterna – low contrast, low saturation, soft shadows
                g.contrast = -0.25f; g.saturation = -0.30f; g.shadows = 0.20f;
                g.highlights = -0.10f; g.tint = -0.08f;
                wheel(g, 0, 175, 0.30f); wheel(g, 2, 60, 0.15f);
                break;
            case 6: // Bleach bypass
                g.saturation = -0.60f; g.contrast = 0.55f; g.shadows = -0.15f;
                g.highlights = 0.10f; g.temperature = -0.05f;
                wheel(g, 0, 210, 0.15f);
                break;
            case 7: // Technicolor nostalgia – warm highlights, rest desaturated
                g.saturation = -0.25f; g.contrast = 0.12f; g.temperature = 0.20f;
                wheel(g, 2, 42, 0.65f); wheel(g, 1, 35, 0.20f);
                g.halation = 0.25f;
                break;
            case 8: // Chłodny thriller
                g.temperature = -0.45f; g.tint = -0.12f; g.saturation = -0.25f; g.contrast = 0.30f;
                g.shadows = -0.20f;
                wheel(g, 0, 205, 0.55f); wheel(g, 2, 170, 0.20f);
                break;
            case 9: // Cyfrowa zieleń
                g.tint = -0.45f; g.saturation = -0.20f; g.contrast = 0.30f; g.shadows = -0.15f;
                wheel(g, 0, 140, 0.55f); wheel(g, 1, 110, 0.30f); wheel(g, 2, 90, 0.25f);
                break;
            case 10: // Noc amerykańska (day for night)
                g.exposure = -0.55f; g.temperature = -0.70f; g.saturation = -0.45f;
                g.contrast = 0.20f; g.highlights = -0.35f;
                wheel(g, 0, 220, 0.50f); wheel(g, 1, 215, 0.40f);
                break;
            case 11: // Neon noc
                g.saturation = 0.40f; g.contrast = 0.30f; g.tint = 0.20f; g.shadows = -0.20f;
                wheel(g, 0, 190, 0.55f); wheel(g, 2, 320, 0.50f);
                g.halation = 0.40f; g.halationSize = 0.6f;
                break;
            case 12: // Pastel
                g.exposure = 0.15f; g.contrast = -0.30f; g.saturation = -0.20f; g.shadows = 0.35f;
                wheel(g, 0, 175, 0.20f); wheel(g, 2, 340, 0.25f);
                break;
            case 13: // Zachód słońca
                g.temperature = 0.55f; g.tint = 0.15f; g.saturation = 0.18f; g.contrast = 0.18f;
                wheel(g, 0, 280, 0.35f); wheel(g, 2, 25, 0.55f);
                g.halation = 0.50f; g.halationSize = 0.65f;
                break;
            case 14: // Vintage film
                g.contrast = -0.15f; g.saturation = -0.22f; g.shadows = 0.30f; g.highlights = -0.15f;
                g.temperature = 0.15f;
                wheel(g, 0, 150, 0.35f); wheel(g, 2, 50, 0.40f);
                g.halation = 0.35f; g.halationSize = 0.4f;
                break;
            case 15: // Matowy film
                g.contrast = -0.25f; g.shadows = 0.40f; g.saturation = -0.15f;
                wheel(g, 0, 215, 0.25f); wheel(g, 2, 45, 0.15f);
                break;
            case 16: // Noir
                g.saturation = -1f; g.contrast = 0.45f; g.shadows = -0.15f;
                break;
            default:
                break;
        }
    }

    private static void wheel(Grade g, int i, float hue, float amt) {
        g.wheelHue[i] = hue;
        g.wheelAmt[i] = amt;
    }
}
