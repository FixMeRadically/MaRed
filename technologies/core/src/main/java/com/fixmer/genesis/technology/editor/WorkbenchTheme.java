package com.fixmer.genesis.technology.editor;

/** Logical control colors. The library never needs the client renderer or its theme registry. */
public record WorkbenchTheme(int panel, int raised, int hover, int selected, int border,
                             int text, int muted, int accent) {
    public enum Role { QUIET, NORMAL, PRIMARY }
    public record Control(int fill, int border, int text, int focus) {}

    private static final double[] LINEAR = new double[256];
    static {
        for (int i = 0; i < LINEAR.length; i++) {
            double value = i / 255.0;
            LINEAR[i] = value <= .04045 ? value / 12.92 : Math.pow((value + .055) / 1.055, 2.4);
        }
    }

    public Control control(Role role, boolean enabled, boolean highlighted, boolean focused) {
        int surface = !enabled ? panel : highlighted ? hover : role == Role.PRIMARY ? selected : raised;
        boolean quiet = role == Role.QUIET;
        int foreground = readable(enabled ? text : muted, quiet && !highlighted ? panel : surface, enabled ? 4.5 : 3.0);
        return new Control(quiet && !highlighted ? 0 : surface,
                quiet ? 0 : role == Role.PRIMARY && enabled ? readable(accent, surface, 3) : border,
                foreground, enabled && focused ? foreground : 0);
    }

    public static int readable(int color, int surface, double target) {
        if (contrast(color, surface) >= target) return color | 0xff000000;
        int extreme = contrast(0xffffff, surface) > contrast(0, surface) ? 0xffffff : 0;
        for (int i = 1; i < 8; i++) {
            int mixed = blend(color, extreme, i / 8f);
            if (contrast(mixed, surface) >= target) return mixed;
        }
        return 0xff000000 | extreme;
    }

    public static double contrast(int a, int b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + .05) / (Math.min(x, y) + .05);
    }

    public static int blend(int a, int b, float t) {
        int red = mix(a >> 16, b >> 16, t), green = mix(a >> 8, b >> 8, t), blue = mix(a, b, t);
        return 0xff000000 | red << 16 | green << 8 | blue;
    }

    private static int mix(int a, int b, float t) { return Math.round((a & 255) * (1 - t) + (b & 255) * t); }
    private static double luminance(int c) {
        return .2126 * LINEAR[(c >> 16) & 255] + .7152 * LINEAR[(c >> 8) & 255] + .0722 * LINEAR[c & 255];
    }
}
