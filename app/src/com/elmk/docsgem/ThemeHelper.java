package com.elmk.docsgem;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

public final class ThemeHelper {
    private static final String PREFS = "elmk_prefs";
    private static final String KEY_DARK = "dark_mode";

    private ThemeHelper() {}

    public static boolean isDark(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return p.getBoolean(KEY_DARK, false);
    }

    public static void setDark(Context ctx, boolean dark) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DARK, dark).apply();
    }

    public static int bgColor(boolean dark) {
        return dark ? Color.parseColor("#101318") : Color.parseColor("#F4F6F9");
    }

    public static int surfaceColor(boolean dark) {
        return dark ? Color.parseColor("#1B2028") : Color.parseColor("#FFFFFF");
    }

    public static int textColor(boolean dark) {
        return dark ? Color.parseColor("#F1F5F9") : Color.parseColor("#0F172A");
    }

    public static int subTextColor(boolean dark) {
        return dark ? Color.parseColor("#94A3B8") : Color.parseColor("#475569");
    }

    public static int accentColor() {
        return Color.parseColor("#0D9488");
    }

    public static void applyCardStyle(View v, boolean dark, int accentBorder) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(surfaceColor(dark));
        gd.setCornerRadius(28f);
        gd.setStroke(3, accentBorder != 0 ? accentBorder : (dark ? Color.parseColor("#2D3748") : Color.parseColor("#CBD5E1")));
        v.setBackground(gd);
    }
}
