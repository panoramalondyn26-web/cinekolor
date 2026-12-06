package pl.cinekolor;

/**
 * Ready-made looks built on the film engine (print-film curve, colour density,
 * skin protection) – based on common cinema grading styles.
 * Each one only sets normal sliders/wheels, so it can be tweaked in PRO after.
 */
public final class Presets {

    public static final String[] NAMES = {
            "Brak",
            "Kinowy",
            "Złoty",
            "Teal & Orange",
            "Kodak 2383",
            "Fuji Eterna",
            "Bleach bypass",
            "Pustynia",
            "Chłodny",
            "Noc",
            "Neon",
            "Vintage",
            "Noir",
    };

    public static final String[] INFO = {
            "Bez stylu – czysty obraz.",
            "Neutralny wygląd taśmy kinowej: miękkie światła, głębokie czernie, naturalna skóra.",
            "Ciepłe, złote światło i turkusowe cienie, delikatna halacja.",
            "Styl wielkich hitów: turkusowe cienie, ciepła skóra.",
            "Klasyczna taśma kinowa do kopii: bogate czernie, ciepło i nasycenie.",
            "Taśma o niskim kontraście: miękko, stonowane kolory, lekko zielonkawe cienie.",
            "Mało koloru, twardy kontrast, srebrzysty połysk – dramat, akcja.",
            "Gorący pomarańcz i turkusowe niebo, mocno nasycone.",
            "Zimny, stonowany, niebieskawy – napięcie i thriller.",
            "Dzień zamieniony w noc: ciemno, niebiesko, mało koloru.",
            "Miejska noc: róż i cyjan, świecące światła.",
            "Wyblakła stara taśma: uniesione czernie, ciepłe światła.",
            "Czarno-biały, mocny kontrast i ziarno.",
    };

    public static final int[][] DOTS = {
            {0xFF888888, 0xFF888888},
            {0xFFD8B48A, 0xFF2E3A40},
            {0xFFE9B44C, 0xFF2E5E5A},
            {0xFFFF8A3D, 0xFF1FB5B0},
            {0xFFE8A05A, 0xFF1E2A2E},
            {0xFFA9B8A8, 0xFF3E4C4A},
            {0xFFB8B8B0, 0xFF2A2A2A},
            {0xFFFF7A1A, 0xFF13A3A8},
            {0xFF4A7DA8, 0xFF1C2A3A},
            {0xFF3D5A80, 0xFF0D1626},
            {0xFFFF3FA4, 0xFF19D3E6},
            {0xFFD9C08C, 0xFF5E7A55},
            {0xFFEEEEEE, 0xFF222222},
    };

    private Presets() {}

    public static void apply(int i, Grade g) {
        g.resetLook();
        switch (i) {
            case 1: // Kinowy – neutral print film
                g.film = 1f; g.skinProtect = 0.8f; g.saturation = -0.08f;
                wheel(g, 0, 200, 0.18f); wheel(g, 2, 40, 0.15f);
                g.halation = 0.15f;
                break;
            case 2: // Złoty
                g.film = 1f; g.skinProtect = 0.6f;
                g.temperature = 0.30f; g.saturation = -0.05f;
                wheel(g, 0, 205, 0.40f); wheel(g, 1, 40, 0.18f); wheel(g, 2, 40, 0.45f);
                g.halation = 0.35f;
                break;
            case 3: // Teal & Orange
                g.film = 1f; g.skinProtect = 0.7f; g.saturation = 0.05f;
                wheel(g, 0, 205, 0.70f); wheel(g, 1, 200, 0.10f); wheel(g, 2, 30, 0.50f);
                break;
            case 4: // Kodak 2383 – rich blacks, warm, saturated, cool-cyan low end
                g.film = 1f; g.skinProtect = 0.5f;
                g.contrast = 0.15f; g.saturation = 0.12f; g.temperature = 0.12f; g.shadows = -0.10f;
                wheel(g, 0, 190, 0.35f); wheel(g, 2, 45, 0.30f);
                g.halation = 0.20f;
                break;
            case 5: // Fuji Eterna – low contrast, low saturation, soft, greenish shadows
                g.film = 0.7f; g.skinProtect = 0.8f;
                g.contrast = -0.30f; g.saturation = -0.30f; g.shadows = 0.10f; g.tint = -0.06f;
                wheel(g, 0, 160, 0.35f); wheel(g, 2, 55, 0.12f);
                g.fade = 0.25f;
                break;
            case 6: // Bleach bypass
                g.film = 1f; g.skinProtect = 0.3f;
                g.saturation = -0.55f; g.contrast = 0.40f; g.shadows = -0.10f;
                wheel(g, 0, 205, 0.12f);
                break;
            case 7: // Pustynia
                g.film = 1f; g.skinProtect = 0.4f;
                g.saturation = 0.35f; g.temperature = 0.30f; g.contrast = 0.10f;
                wheel(g, 0, 188, 0.60f); wheel(g, 1, 30, 0.30f); wheel(g, 2, 32, 0.45f);
                break;
            case 8: // Chłodny
                g.film = 1f; g.skinProtect = 0.6f;
                g.temperature = -0.40f; g.tint = -0.08f; g.saturation = -0.25f; g.contrast = 0.15f;
                wheel(g, 0, 210, 0.50f); wheel(g, 2, 185, 0.15f);
                break;
            case 9: // Noc (day for night)
                g.film = 1f;
                g.exposure = -0.55f; g.temperature = -0.65f; g.saturation = -0.45f;
                g.highlights = -0.30f;
                wheel(g, 0, 222, 0.50f); wheel(g, 1, 215, 0.35f);
                break;
            case 10: // Neon
                g.film = 1f; g.skinProtect = 0.4f;
                g.saturation = 0.35f; g.tint = 0.15f; g.contrast = 0.10f;
                wheel(g, 0, 190, 0.60f); wheel(g, 2, 318, 0.45f);
                g.halation = 0.45f; g.halationSize = 0.6f;
                break;
            case 11: // Vintage
                g.film = 0.8f; g.skinProtect = 0.5f;
                g.saturation = -0.22f; g.temperature = 0.15f; g.contrast = -0.10f;
                wheel(g, 0, 150, 0.30f); wheel(g, 2, 48, 0.40f);
                g.fade = 0.55f;
                g.halation = 0.30f; g.halationSize = 0.4f;
                break;
            case 12: // Noir
                g.film = 1f; g.saturation = -1f; g.contrast = 0.30f;
                break;
            default:
                break;
        }
    }

    /** Grain that suits the preset (used when the user hasn't set grain). */
    public static float suggestedGrain(int i) {
        switch (i) {
            case 11: return 0.45f;
            case 12: return 0.50f;
            case 6: return 0.35f;
            case 0: return 0f;
            default: return 0.20f;
        }
    }

    private static void wheel(Grade g, int i, float hue, float amt) {
        g.wheelHue[i] = hue;
        g.wheelAmt[i] = amt;
    }
}
