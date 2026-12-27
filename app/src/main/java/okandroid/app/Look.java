package okandroid.app;

import android.content.Context;
import android.graphics.Typeface;

/** The colors and letters of the app: a dungeon by torchlight. */
final class Look {

    static final int ROCK = 0xFF14100E;
    static final int GOLD = 0xFFE0AE4E;
    static final int GOLD_DARK = 0xFF7A5423;
    static final int FLAME = 0xFFFF9A2E;
    static final int PARCHMENT = 0xFFEBDCBC;
    static final int PARCHMENT_DIM = 0xFFBCA988;

    private static Typeface title;
    private static Typeface body;
    private static Typeface bold;

    private Look() {
    }

    /** Blackletter, for the title, headings and buttons */
    static synchronized Typeface title(Context context) {
        if (title == null) {
            title = font(context, "fonts/GrenzeGotisch.ttf", 700);
        }
        return title;
    }

    static synchronized Typeface body(Context context) {
        if (body == null) {
            body = font(context, "fonts/Grenze.ttf", 450);
        }
        return body;
    }

    static synchronized Typeface bold(Context context) {
        if (bold == null) {
            bold = font(context, "fonts/Grenze.ttf", 650);
        }
        return bold;
    }

    private static Typeface font(Context context, String file, int weight) {
        return new Typeface.Builder(context.getAssets(), file).setFontVariationSettings("'wght' " + weight)
                .setWeight(weight).setFallback("serif").build();
    }
}
