package dev.lowtide;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public final class LowtideScreen extends Screen {
    private static final int WHITE = 0xFFFFFF;

    // Small hand-made pixel icons: '#' is a filled pixel.
    private static final String[] SWORD = {
        ".......###", "......####", ".....####.", "....####..", "#..####...",
        "##.###....", ".####.....", "..##......", ".####.....", "##..##...."};
    private static final String[] PEOPLE = {
        "..##......", ".####..##.", ".####.####", "..##..####", ".......##.",
        ".####.....", "######.##.", "##########", "##########", ".........."};
    private static final String[] GEAR = {
        "....##....", ".#.####.#.", "..######..", ".###..###.", "###....###",
        "###....###", ".###..###.", "..######..", ".#.####.#.", "....##...."};
    private static final String[] PICTURE = {
        "##########", "#........#", "#.##.....#", "#.##.....#", "#.....#..#",
        "#....###.#", "#.#.#####.", "##########", "##########", ".........."};
    private static final String[] FOLDER = {
        "..........", "####......", "#####.....", "##########", "#........#",
        "#........#", "#........#", "#........#", "##########", ".........."};
    private static final String[] POWER = {
        "....##....", "....##....", ".##.##.##.", "##..##..##", "##..##..##",
        "##......##", "##......##", "###....###", ".########.", "...####..."};
    private static final String[] WAVE = {
        "..........", "..........", ".##....##.", "####..####", "#..####..#",
        "..........", ".##....##.", "####..####", "#..####..#", ".........."};

    private record Entry(String label, String[] icon, int y, int h, boolean big, Runnable action) {}

    private final List<Entry> entries = new ArrayList<>();
    private final float[] hover = new float[10];
    private long opened = System.nanoTime();
    private long lastFrame = opened;
    private boolean left;
    private boolean settingsMode;
    private int accent = Settings.accent(Background.accent);
    private int shade = 0x04101A;
    private long copiedAt;
    private int top;

    public LowtideScreen() {
        super(Component.literal("Low UI"));
    }

    @Override
    protected void init() {
        Background.start();
        if (left) {
            // Replay the entrance when coming back from another screen.
            opened = System.nanoTime();
            left = false;
        }
        top = Math.max(8, (height - 218) / 2);
        buildEntries();
    }

    private void buildEntries() {
        entries.clear();
        int y = top + 50;
        if (settingsMode) {
            entries.add(new Entry("DONE", WAVE, y, 30, true, () -> {
                settingsMode = false;
                buildEntries();
            }));
            y += 36;
            y = option("Position: " + Settings.POSITIONS[Settings.position], PEOPLE,
                    y, () -> Settings.position = (Settings.position + 1) % Settings.POSITIONS.length);
            y = option("Color: " + Settings.COLOR_NAMES[Settings.color], PICTURE,
                    y, () -> Settings.color = (Settings.color + 1) % Settings.COLOR_NAMES.length);
            y = option("Glow: " + (Settings.glow ? "On" : "Off"), GEAR,
                    y, () -> Settings.glow = !Settings.glow);
            option("Video: " + Settings.QUALITY[Settings.quality], FOLDER, y, () -> {
                Settings.quality = (Settings.quality + 1) % Settings.QUALITY.length;
                Background.restart();
            });
            return;
        }
        entries.add(new Entry("PLAY", SWORD, y, 30, true,
                () -> minecraft.gui.setScreen(new SelectWorldScreen(this))));
        y += 36;
        y = add("Multiplayer", PEOPLE, y, () -> minecraft.gui.setScreen(new JoinMultiplayerScreen(this)));
        y = add("Options", GEAR, y, () -> minecraft.gui.setScreen(new OptionsScreen(this, minecraft.options)));
        y = add("Next background", PICTURE, y, Background::cycle);
        y = add("Customize", WAVE, y, () -> {
            settingsMode = true;
            buildEntries();
        });
        y = add("Copy folder path", FOLDER, y, () -> {
            minecraft.keyboardHandler.setClipboard(LowtideClient.folder.toAbsolutePath().toString());
            copiedAt = System.nanoTime();
        });
        add("Quit", POWER, y, minecraft::stop);
    }

    /** A setting: changes it, saves, and redraws the list so the label updates. */
    private int option(String label, String[] icon, int y, Runnable change) {
        return add(label, icon, y, () -> {
            change.run();
            Settings.save();
            buildEntries();
        });
    }

    private int dx() {
        return switch (Settings.position) {
            case 1 -> (width - 148) / 2 - 4;
            case 2 -> width - 164;
            default -> 0;
        };
    }

    private float dir() {
        return Settings.position == 2 ? -1f : 1f;
    }

    private int add(String label, String[] icon, int y, Runnable action) {
        entries.add(new Entry(label, icon, y, 18, false, action));
        return y + 20;
    }

    private boolean over(Entry e, double mx, double my) {
        return mx - dx() >= 4 && mx - dx() < 152 && my >= e.y && my < e.y + e.h;
    }

    private static int argb(float alpha, int rgb) {
        return (int) (Math.max(0f, Math.min(1f, alpha)) * 255) << 24 | rgb;
    }

    /** 0 to 1 with a soft landing, starting after the given delay. */
    private float intro(float delay) {
        float t = (System.nanoTime() - opened) / 1_000_000_000f - delay;
        t = Math.max(0f, Math.min(1f, t / 0.45f));
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    /** Soft halo around a rectangle: faint layers that only cover the area outside it. */
    private static void glow(GuiGraphicsExtractor g, int x, int y, int w, int h, int rgb, float strength) {
        if (!Settings.glow || strength <= 0.01f) return;
        int c = argb(strength * 0.07f, rgb);
        for (int k = 8; k >= 1; k--) {
            int e = k * 2;
            g.fill(x - e, y - e, x + w + e, y, c);
            g.fill(x - e, y + h, x + w + e, y + h + e, c);
            g.fill(x - e, y, x, y + h, c);
            g.fill(x + w, y, x + w + e, y + h, c);
        }
    }

    private static void icon(GuiGraphicsExtractor g, String[] rows, int x, int y, int size, int color) {
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < rows[r].length(); c++) {
                if (rows[r].charAt(c) == '#') {
                    g.fill(x + c * size, y + r * size, x + (c + 1) * size, y + (r + 1) * size, color);
                }
            }
        }
    }

    private void bigText(GuiGraphicsExtractor g, String text, float x, float y, float scale, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(font, Fonts.of(text), 0, 0, color, true);
        g.pose().popMatrix();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        Background.draw(g, width, height, mouseX, mouseY);

        long now = System.nanoTime();
        float step = Math.min(0.1f, (now - lastFrame) / 1_000_000_000f);
        lastFrame = now;
        // Glide towards the background's color instead of snapping to it.
        accent = Palette.mix(accent, Settings.accent(Background.accent), Math.min(1f, step * 6f));
        shade = Palette.mix(0x05080C, accent, 0.10f);
        for (int i = 0; i < entries.size(); i++) {
            float target = over(entries.get(i), mouseX, mouseY) ? 1f : 0f;
            hover[i] += (target - hover[i]) * Math.min(1f, step * 12f);
        }

        // Smooth shade behind the menu, following it to the left, middle or right.
        float grow = intro(0f);
        if (Settings.position == 0) {
            int panel = Math.round(Math.min(width, 260) * grow);
            for (int x = 0; x < panel; x += 2) {
                float t = 1f - (float) x / panel;
                g.fill(x, 0, Math.min(x + 2, panel), height, argb(0.82f * t * (2f - t) * t, shade));
            }
        } else {
            int c = dx() + 78, half = 150;
            for (int x = Math.max(0, c - half); x < Math.min(width, c + half); x += 2) {
                float t = 1f - Math.abs(x - c) / (float) half;
                g.fill(x, 0, x + 2, height, argb(0.78f * t * t * (3f - 2f * t) * grow, shade));
            }
        }
        for (int i = 0; i < 20; i++) {
            g.fill(0, height - 40 + i * 2, width, height - 38 + i * 2, argb(i * 0.028f, shade));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        long now = System.nanoTime();
        float clock = (now - opened) / 1_000_000_000f;
        float breathe = 0.5f + 0.5f * (float) Math.sin(clock * 2.2f);
        int muted = Palette.mix(accent, WHITE, 0.55f);

        // Everything sits a little further to the left.
        g.pose().pushMatrix();
        g.pose().translate(-6f + dx(), 0f);

        // Logo and title.
        float head = intro(0f);
        if (head > 0.05f) {
            g.pose().pushMatrix();
            g.pose().translate((head - 1f) * 30f * dir(), 0f);
            glow(g, 14, top, 24, 24, accent, 0.9f * head);
            g.fill(15, top, 37, top + 24, argb(head, WHITE));
            g.fill(14, top + 1, 38, top + 23, argb(head, WHITE));
            icon(g, WAVE, 16, top + 2, 2, argb(head, Palette.mix(0x05080C, accent, 0.35f)));
            if (Settings.glow) for (int[] o : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
                bigText(g, "LOW UI", 44 + o[0] * 1.5f, top + 1 + o[1] * 1.5f, 2f, argb(0.28f * head, accent));
            }
            bigText(g, "LOW UI", 44, top + 1, 2f, argb(head, WHITE));
            g.text(font, Fonts.of("Java Edition 26.3"), 44, top + 19, argb(head, muted), true);
            g.pose().popMatrix();

            int line = Math.round(140 * head);
            g.fill(14, top + 36, 14 + line, top + 37, argb(0.6f, WHITE));
            // A marker that sails back and forth along the divider.
            float sail = 0.5f - 0.5f * (float) Math.cos(clock * 0.8f);
            g.pose().pushMatrix();
            g.pose().translate(13f + sail * Math.max(0, line - 2), 0f);
            glow(g, 0, top + 35, 3, 3, accent, 0.8f * head);
            g.fill(0, top + 35, 3, top + 38, argb(head, accent));
            g.pose().popMatrix();
        }

        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            float in = intro(0.08f + i * 0.06f);
            if (in <= 0.05f) continue;
            float h = hover[i];

            g.pose().pushMatrix();
            g.pose().translate((in - 1f) * 40f * dir(), 0f);
            // Resting plate for PLAY, sweeping highlight for whatever is hovered.
            if (e.big) glow(g, 10, e.y, 148, e.h, accent, (0.55f + 0.45f * breathe) * in);
            else glow(g, 10, e.y, 148, e.h, accent, 0.9f * h * in);
            if (e.big) g.fill(10, e.y, 158, e.y + e.h, argb((0.14f + 0.12f * breathe) * in, accent));
            int sweep = Math.round(148 * h);
            for (int s = 0; s < sweep; s += 4) {
                g.fill(10 + s, e.y, 10 + Math.min(s + 4, sweep), e.y + e.h,
                        argb(0.45f * h * (1f - s / 148f), accent));
            }
            // Side bar grows from the middle.
            int half = Math.round(e.h / 2f * (e.big ? 1f : h));
            g.fill(10, e.y + e.h / 2 - half, 12, e.y + e.h / 2 + half, argb(in, accent));

            g.pose().translate(h * 6f, 0f);
            int color = argb(in, Palette.mix(WHITE, accent, h * 0.35f));
            int size = e.big ? 2 : 1;
            icon(g, e.icon, 18, e.y + (e.h - 10 * size) / 2, size, color);
            if (e.big) {
                bigText(g, e.label, 46, e.y + 7, 2f, color);
            } else {
                g.text(font, Fonts.of(e.label), 36, e.y + 5, color, true);
            }
            g.pose().popMatrix();
        }
        g.pose().popMatrix();

        // Clock, top right.
        float late = intro(0.25f);
        if (late > 0.05f) {
            String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
            bigText(g, time, width - font.width(Fonts.of(time)) * 2 - 10, 10 - (1f - late) * 16f, 2f, argb(late, WHITE));
            String mods = FabricLoader.getInstance().getAllMods().size() + " mods loaded";
            g.text(font, Fonts.of(mods), width - font.width(Fonts.of(mods)) - 8, height - 12, argb(late, muted), true);
            g.text(font, Fonts.of("Minecraft 26.3 (c) Mojang AB"), 8, height - 12, argb(late, WHITE), true);
        }

        // Popup that slides in from the right.
        boolean copied = copiedAt != 0 && now - copiedAt < 2_000_000_000L;
        String note = copied ? "Folder path copied!" : Background.status;
        if (!note.isEmpty()) {
            float slide = copied ? Math.min(1f, (now - copiedAt) / 200_000_000f) : 1f;
            int w = font.width(Fonts.of(note));
            g.pose().pushMatrix();
            g.pose().translate((1f - slide) * (w + 20), 0f);
            g.fill(width - w - 14, 32, width - 6, 48, argb(0.8f, shade));
            g.fill(width - w - 14, 32, width - w - 12, 48, argb(1f, accent));
            g.text(font, Fonts.of(note), width - w - 9, 36, argb(1f, WHITE), true);
            g.pose().popMatrix();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 || event.button() == 1) {
            for (Entry e : entries) {
                if (over(e, event.x(), event.y())) {
                    e.action.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        Path last = null;
        for (Path p : paths) {
            if (!Files.isRegularFile(p) || !Media.supported(p)) {
                Background.status = "Unsupported file: " + p.getFileName();
                continue;
            }
            try {
                Path dest = LowtideClient.folder.resolve(p.getFileName().toString());
                if (!Files.exists(dest) || !Files.isSameFile(p, dest)) {
                    Background.release();
                    Files.copy(p, dest, StandardCopyOption.REPLACE_EXISTING);
                }
                last = dest;
            } catch (IOException e) {
                Background.status = "Could not import " + p.getFileName();
            }
        }
        if (last != null) Background.load(last);
    }

    @Override
    public void removed() {
        left = true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
