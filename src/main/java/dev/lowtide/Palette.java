package dev.lowtide;

import java.awt.Color;

/** Picks a menu color from a background frame. */
public final class Palette {
    public static final int NEUTRAL = 0xDDE6EE;

    /** The most prominent colorful hue, brightened so it stays readable. Returns 0xRRGGBB. */
    public static int accent(int[] argb) {
        float[] weight = new float[24], hueSum = new float[24];
        float[] hsb = new float[3];
        int step = Math.max(1, argb.length / 4000) | 1, samples = 0;
        for (int i = 0; i < argb.length; i += step) {
            int p = argb[i];
            if (p >>> 24 < 128) continue;
            samples++;
            Color.RGBtoHSB(p >> 16 & 255, p >> 8 & 255, p & 255, hsb);
            if (hsb[1] < 0.2f || hsb[2] < 0.2f) continue;
            int bin = Math.min(23, (int) (hsb[0] * 24));
            float w = hsb[1] * hsb[2];
            weight[bin] += w;
            hueSum[bin] += hsb[0] * w;
        }
        int best = 0;
        for (int i = 1; i < 24; i++) if (weight[i] > weight[best]) best = i;
        // Mostly black, white or grey pictures get a neutral color.
        if (samples == 0 || weight[best] < samples * 0.01f) return NEUTRAL;
        return Color.HSBtoRGB(hueSum[best] / weight[best], 0.55f, 1f) & 0xFFFFFF;
    }

    /** Blends two 0xRRGGBB colors. */
    public static int mix(int a, int b, float t) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) {
            int x = a >> s & 255, y = b >> s & 255;
            out |= Math.round(x + (y - x) * t) << s;
        }
        return out;
    }
}
