package dev.lowtide;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** The options on the Customize screen, saved in config/lowtide/settings.properties. */
public final class Settings {
    public static final String[] POSITIONS = {"Left", "Center", "Right"};
    public static final String[] COLOR_NAMES = {"Auto", "Cyan", "Pink", "Purple", "Orange", "Green", "White"};
    private static final int[] COLORS = {0, 0x7FE0E8, 0xFF8FC7, 0xB690FF, 0xFFB366, 0x8FEFA0, 0xFFFFFF};
    public static final String[] QUALITY = {"720p 60fps", "1080p 60fps"};

    public static int position;
    public static int color;
    public static boolean glow = true;
    public static int quality;

    private static Path file;

    public static int maxW() {
        return quality == 1 ? 1920 : 1280;
    }

    public static int maxH() {
        return quality == 1 ? 1080 : 720;
    }

    /** The menu color: the one taken from the background, or the one picked on the Customize screen. */
    public static int accent(int auto) {
        return color <= 0 || color >= COLORS.length ? auto : COLORS[color];
    }

    public static void load(Path path) {
        file = path;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(path)) {
            p.load(r);
        } catch (IOException ignored) {
            return;
        }
        position = clamp(p.getProperty("position"), POSITIONS.length);
        color = clamp(p.getProperty("color"), COLOR_NAMES.length);
        quality = clamp(p.getProperty("quality"), QUALITY.length);
        glow = !"false".equals(p.getProperty("glow"));
    }

    public static void save() {
        if (file == null) return;
        Properties p = new Properties();
        p.setProperty("position", String.valueOf(position));
        p.setProperty("color", String.valueOf(color));
        p.setProperty("quality", String.valueOf(quality));
        p.setProperty("glow", String.valueOf(glow));
        try (Writer w = Files.newBufferedWriter(file)) {
            p.store(w, "Low UI settings");
        } catch (IOException ignored) {
            // not saved this time
        }
    }

    private static int clamp(String s, int size) {
        try {
            return Math.max(0, Math.min(size - 1, Integer.parseInt(s.trim())));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private Settings() {}
}
