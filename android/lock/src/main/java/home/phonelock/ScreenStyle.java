package home.phonelock;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.TextView;

/**
 * The look of the child's built-in screens (Wi-Fi, Bluetooth, Chat; see {@link BuiltInApps}): the home screen's
 * dark background, rounded cards and pill buttons, and the colours they use, so the screens match each other.
 */
final class ScreenStyle {
    static final int TEXT = Color.WHITE;
    static final int MUTED = Color.rgb(160, 168, 186);
    /** A card on the dark background. */
    static final int CARD = Color.argb(26, 255, 255, 255);

    static final int ACCENT = Color.rgb(120, 170, 255);
    /** An ordinary button, such as Done. */
    static final int BUTTON = Color.rgb(52, 60, 84);
    /** Text on an {@link #ACCENT} button. */
    static final int ON_ACCENT = Color.rgb(12, 13, 18);

    /**
     * The family chat's colours for parents, on this dark background, picked by a parent's colour number (see
     * {@link ChatHistory.Person#n}): number 1 is the first entry, and they repeat after the last. The parent app
     * uses the same colours in the same order (ChatColours.kt), so a parent looks the same in both apps. The
     * child is always {@link #ACCENT}, which none of these is.
     */
    private static final int[] PEOPLE = {
        Color.rgb(255, 138, 128), // coral
        Color.rgb(255, 213, 79), // amber
        Color.rgb(129, 199, 132), // green
        Color.rgb(206, 147, 216), // purple
        Color.rgb(77, 208, 225), // teal
        Color.rgb(244, 143, 177), // pink
        Color.rgb(255, 171, 145), // orange
        Color.rgb(197, 225, 165), // lime
    };

    /** A parent's chat colour by their colour number; {@link #MUTED} for 0 (a parent this phone doesn't know). */
    static int person(int n) {
        if (n <= 0) return MUTED;
        return PEOPLE[(n - 1) % PEOPLE.length];
    }

    /** {@code color} with its opacity set to {@code alpha} (0 to 255), for a tinted background. */
    static int tint(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private ScreenStyle() {}

    /** The home screen's background, so a built-in screen feels like part of it. */
    static GradientDrawable background() {
        return new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[] {Color.rgb(28, 34, 52), Color.rgb(12, 13, 18)});
    }

    static TextView text(Context c, String s, int sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    /** A centred label on a rounded button shape; the caller sets its size and click handler. */
    static TextView pill(Context c, String label, int color) {
        TextView t = text(c, label, 16, TEXT);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(c, color, 26));
        return t;
    }

    static GradientDrawable rounded(Context c, int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
