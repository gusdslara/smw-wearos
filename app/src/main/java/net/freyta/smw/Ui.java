package net.freyta.smw;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.widget.Button;
import android.widget.TextView;

import java.util.Locale;

/** Colors, sizes and texts shared by the phone screens (same look as the companion app). */
final class Ui {
    static final int ACCENT = 0xFFFF4D3D;

    private Ui() {}

    static boolean pt() { return Locale.getDefault().getLanguage().equals("pt"); }

    static String t(String pt, String en) { return pt() ? pt : en; }

    static boolean night(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    static int color(Context ctx, String token) {
        boolean n = night(ctx);
        switch (token) {
            case "bg": return n ? 0xFF0E0E10 : 0xFFF6F6F7;
            case "card": return n ? 0xFF18181C : 0xFFFFFFFF;
            case "fg": return n ? 0xFFF2F2F3 : 0xFF141416;
            case "muted": return n ? 0xFFA3A3AB : 0xFF5C5C66;
            case "line": return n ? 0xFF2A2A30 : 0xFFDCDCE0;
            case "ok": return n ? 0xFF3CCF6E : 0xFF16853F;
            case "err": return n ? 0xFFFF6B5E : 0xFFC42B1C;
            default: return 0xFF888888;
        }
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static TextView text(Context c, float sp, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        v.setLineSpacing(0, 1.2f);
        if (bold) v.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        return v;
    }

    static GradientDrawable round(Context c, int fill, int stroke, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radius));
        if (stroke != 0) d.setStroke(dp(c, 1), stroke);
        return d;
    }

    /** Filled button, 52dp high, with ripple and focus feedback. */
    static Button button(Context c, String label, int fill, int fg) {
        Button b = new Button(c);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextColor(fg);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), round(c, fill, 0, 12), null));
        b.setMinHeight(dp(c, 52));
        b.setStateListAnimator(null);
        return b;
    }
}
