package pl.cinekolor;

/** Ready-made cinematic looks. Each just sets the normal sliders/wheels, so you can tweak it after. */
public final class Presets {

    public static final String[] NAMES = {
            "Brak", "Złoty kinowy", "Teal & Orange", "Zachód słońca",
            "Chłodny thriller", "Vintage film", "Matowy film", "Noir"
    };

    /** Colour for the little preset dot (two-tone). */
    public static final int[][] DOTS = {
            {0xFF888888, 0xFF888888},
            {0xFFE9B44C, 0xFF2E5E5A},
            {0xFFFF8A3D, 0xFF1FB5B0},
            {0xFFFF6B35, 0xFF8E3B6A},
            {0xFF4A7DA8, 0xFF1C2A3A},
            {0xFFD9C08C, 0xFF5E7A55},
            {0xFFB7A99A, 0xFF4E5560},
            {0xFFEEEEEE, 0xFF222222},
    };

    private Presets() {}

    /** Applies preset i to g (keeps picked colours and user LUT). */
    public static void apply(int i, Grade g) {
        g.resetLook();
        switch (i) {
            case 1: // Złoty kinowy
                g.temperature = 0.35f; g.contrast = 0.22f; g.saturation = 0.08f;
                g.shadows = -0.15f; g.highlights = 0.05f;
                wheel(g, 0, 205, 0.40f); wheel(g, 1, 40, 0.20f); wheel(g, 2, 38, 0.45f);
                g.halation = 0.30f; g.halationSize = 0.5f;
                break;
            case 2: // Teal & Orange
                g.contrast = 0.28f; g.saturation = 0.12f; g.temperature = 0.08f;
                wheel(g, 0, 196, 0.70f); wheel(g, 1, 30, 0.12f); wheel(g, 2, 28, 0.55f);
                break;
            case 3: // Zachód słońca
                g.temperature = 0.55f; g.tint = 0.15f; g.saturation = 0.18f; g.contrast = 0.18f;
                wheel(g, 0, 280, 0.35f); wheel(g, 2, 25, 0.55f);
                g.halation = 0.45f; g.halationSize = 0.65f;
                break;
            case 4: // Chłodny thriller
                g.temperature = -0.45f; g.tint = -0.12f; g.saturation = -0.25f; g.contrast = 0.30f;
                g.shadows = -0.20f;
                wheel(g, 0, 205, 0.55f); wheel(g, 2, 170, 0.20f);
                break;
            case 5: // Vintage film
                g.contrast = -0.15f; g.saturation = -0.22f; g.shadows = 0.30f; g.highlights = -0.15f;
                g.temperature = 0.15f;
                wheel(g, 0, 150, 0.35f); wheel(g, 2, 50, 0.40f);
                g.halation = 0.35f; g.halationSize = 0.4f;
                break;
            case 6: // Matowy film
                g.contrast = -0.25f; g.shadows = 0.40f; g.saturation = -0.15f;
                wheel(g, 0, 215, 0.25f); wheel(g, 2, 45, 0.15f);
                break;
            case 7: // Noir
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
