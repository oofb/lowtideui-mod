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
    private final float[] hover = new float[6];
    private final long[] pressed = new long[6];
    private long opened = System.nanoTime();
    private long lastFrame = opened;
    private boolean left;
    private long copiedAt;
    private int accent = Background.accent;
    private int shade = 0x04101A;
    private int top;

    private static final String[] TAGS = {"Java Edition 26.3", "Press PLAY to dive in", "Drop a GIF or video in"};

    private static final int CARD_X = 12, CARD_W = 178, CARD_H = 198;

    public LowtideScreen() {
        super(Component.literal("Low UI"));
    }

    @Override
    protected void init() {
        Background.start();
        Background.replayZoom();
        if (left) {
            opened = System.nanoTime();
            left = false;
        }
        entries.clear();
        top = Math.max(6, (height - CARD_H) / 2);
        int y = top + 54;
        entries.add(new Entry("PLAY", SWORD, y, 30, true,
                () -> minecraft.gui.setScreen(new SelectWorldScreen(this))));
        y += 36;
        y = add("Multiplayer", PEOPLE, y, () -> minecraft.gui.setScreen(new JoinMultiplayerScreen(this)));
        y = add("Options", GEAR, y, () -> minecraft.gui.setScreen(new OptionsScreen(this, minecraft.options)));
        y = add("Next background", PICTURE, y, Background::cycle);
        y = add("Copy folder path", FOLDER, y, () -> {
            minecraft.keyboardHandler.setClipboard(LowtideClient.folder.toAbsolutePath().toString());
            copiedAt = System.nanoTime();
        });
        add("Quit", POWER, y, minecraft::stop);
    }

    private int add(String label, String[] icon, int y, Runnable action) {
        entries.add(new Entry(label, icon, y, 18, false, action));
        return y + 20;
    }

    private boolean over(Entry e, double mx, double my) {
        return mx >= CARD_X + 6 && mx < CARD_X + CARD_W - 6 && my >= e.y && my < e.y + e.h;
    }

    private static int argb(float alpha, int rgb) {
        return (int) (Math.max(0f, Math.min(1f, alpha)) * 255) << 24 | rgb;
    }

    /** Springy 0 to 1 that overshoots slightly, starting after a delay. */
    private float intro(float delay) {
        float t = (System.nanoTime() - opened) / 1_000_000_000f - delay;
        t = Math.max(0f, Math.min(1f, t / 0.6f));
        float c1 = 1.4f, c3 = c1 + 1f, u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    }

    private static float fade(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static int inset(int i, int h, int r) {
        int d = Math.min(i, h - 1 - i);
        if (d >= r) return 0;
        double dy = r - d - 0.5;
        return (int) Math.ceil(r - Math.sqrt(r * r - dy * dy));
    }

    /** Frosted, rounded glass: soft body, bright rim, top highlight and an optional moving shine. */
    public static void glass(GuiGraphicsExtractor g, int x, int y, int w, int h, int r,
                              float alpha, int tint, float rim, float shine) {
        for (int i = 0; i < h; i++) {
            int in = inset(i, h, r);
            float t = h <= 1 ? 0f : (float) i / (h - 1);
            g.fill(x + in, y + i, x + w - in, y + i + 1, argb(alpha * (1.35f - 0.7f * t), tint));
            if (shine >= 0f) {
                int sx = x + Math.round(shine * (w + h)) - i / 2 - 14;
                int a = Math.max(sx, x + in), b = Math.min(sx + 12, x + w - in);
                if (b > a) g.fill(a, y + i, b, y + i + 1, argb(0.13f, 0xFFFFFF));
            }
        }
        // rim
        for (int i = 0; i < h; i++) {
            int in = inset(i, h, r);
            boolean edgeRow = i == 0 || i == h - 1;
            float a = rim * (i < h / 2 ? 1f : 0.55f);
            if (edgeRow) {
                g.fill(x + in, y + i, x + w - in, y + i + 1, argb(a, 0xFFFFFF));
            } else {
                int near = inset(i < h / 2 ? i - 1 : i + 1, h, r);
                int cap = Math.max(1, near - in + 1);
                g.fill(x + in, y + i, x + in + cap, y + i + 1, argb(a, 0xFFFFFF));
                g.fill(x + w - in - cap, y + i, x + w - in, y + i + 1, argb(a, 0xFFFFFF));
            }
        }
        if (h > 6) g.fill(x + r, y + 1, x + w - r, y + 2, argb(rim * 0.9f, 0xFFFFFF));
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
        g.text(font, text, 0, 0, color, true);
        g.pose().popMatrix();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        Background.draw(g, width, height, mouseX, mouseY);

        long now = System.nanoTime();
        float step = Math.min(0.1f, (now - lastFrame) / 1_000_000_000f);
        lastFrame = now;
        accent = Palette.mix(accent, Background.accent, Math.min(1f, step * 6f));
        shade = Palette.mix(0x05080C, accent, 0.10f);
        for (int i = 0; i < entries.size(); i++) {
            float target = over(entries.get(i), mouseX, mouseY) ? 1f : 0f;
            hover[i] += (target - hover[i]) * Math.min(1f, step * 14f);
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
        int muted = Palette.mix(accent, WHITE, 0.6f);

        // Soft glass bubbles drift upwards behind the card.
        float bubbleIn = fade(clock / 1.5f);
        for (int i = 0; i < 12; i++) {
            float size = 5 + (i * 7) % 9;
            float speed = 9f + (i * 5) % 11;
            float yy = height + 20 - ((clock * speed + i * 37f) % (height + 40f));
            float xx = ((i * 0.6180339f) % 1f) * width + (float) Math.sin(clock * 0.7f + i) * 7f;
            int s = Math.round(size);
            glass(g, Math.round(xx), Math.round(yy), s, s, s / 2, 0.10f * bubbleIn, 0xFFFFFF, 0.30f * bubbleIn, -1f);
        }

        // The card grows out of the left edge.
        float card = intro(0f);
        float cardFade = fade(card * 1.5f);
        g.pose().pushMatrix();
        g.pose().translate((card - 1f) * 50f, 0f);
        float shine = (clock * 0.28f) % 3.2f;
        int cardSlide = Math.round((card - 1f) * 50f);
        // Liquid glass: the real background, blurred, with a white haze and a soft bright edge.
        Background.drawBlur(g, CARD_X, top, CARD_W, CARD_H, 9, cardSlide);
        glass(g, CARD_X, top, CARD_W, CARD_H, 9, 0.13f * cardFade, 0xEAF2FF, 0.0f, -1f);
        glass(g, CARD_X, top, CARD_W, CARD_H, 9, 0.16f * cardFade, shade, 0.30f * cardFade,
                shine <= 1f ? shine : -1f);

        // Logo floats gently.
        float bob = (float) Math.sin(clock * 1.6f) * 1.5f;
        glass(g, CARD_X + 10, Math.round(top + 9 + bob), 26, 26, 8, 0.5f * cardFade, accent, 0.9f * cardFade, -1f);
        icon(g, WAVE, CARD_X + 13, Math.round(top + 12 + bob), 2, argb(cardFade, WHITE));
        float cx = CARD_X + 44;
        String title = "LOW UI";
        for (int ci = 0; ci < title.length(); ci++) {
            String ch = String.valueOf(title.charAt(ci));
            float wave = (float) Math.sin(clock * 3f + ci * 0.7f) * 1.3f * fade(clock - 0.8f);
            bigText(g, ch, cx, top + 10 + wave, 2f, argb(cardFade, WHITE));
            cx += font.width(ch) * 2f;
        }
        float phase = clock % 3.5f;
        float tagA = Math.min(1f, Math.min(phase * 3f, (3.5f - phase) * 3f));
        g.text(font, TAGS[(int) (clock / 3.5f) % TAGS.length], CARD_X + 44, top + 27, argb(cardFade * tagA, muted), true);
        // Divider with a gliding bead.
        g.fill(CARD_X + 10, top + 43, CARD_X + CARD_W - 10, top + 44, argb(0.35f * cardFade, WHITE));
        float sail = 0.5f - 0.5f * (float) Math.cos(clock * 0.9f);
        g.fill(CARD_X + 10 + Math.round(sail * (CARD_W - 24)), top + 42, CARD_X + 14 + Math.round(sail * (CARD_W - 24)),
                top + 45, argb(cardFade, accent));

        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            float in = intro(0.12f + i * 0.07f);
            if (in <= 0.02f) continue;
            float a = fade(in * 1.4f);
            float h = hover[i];
            float press = fade(1f - (now - pressed[i]) / 320_000_000f);
            int grow = Math.round(h * 3f);
            int px = CARD_X + 6 - grow + Math.round((in - 1f) * -30f), pw = CARD_W - 12 + grow * 2;

            if (e.big) {
                Background.drawBlur(g, px, e.y, pw, e.h, 8, Math.round((card - 1f) * 50f));
                glass(g, px, e.y, pw, e.h, 8, (0.30f + 0.12f * breathe + 0.2f * h) * a, accent,
                        (0.7f + 0.3f * h) * a, ((clock * 0.5f) % 2.4f) <= 1f ? (clock * 0.5f) % 2.4f : -1f);
            } else if (h > 0.02f) {
                glass(g, px, e.y, pw, e.h, 7, 0.34f * h * a, accent, 0.8f * h * a, -1f);
            }
            if (press > 0f) g.fill(px + 3, e.y + 3, px + pw - 3, e.y + e.h - 3, argb(0.35f * press, WHITE));

            int color = argb(a, Palette.mix(WHITE, accent, h * 0.3f));
            int size = e.big ? 2 : 1;
            int ox = px + 9 + Math.round(h * 4f);
            icon(g, e.icon, ox, e.y + (e.h - 10 * size) / 2, size, color);
            if (e.big) bigText(g, e.label, ox + 28, e.y + 7, 2f, color);
            else g.text(font, e.label, ox + 18, e.y + 5, color, true);
        }
        g.pose().popMatrix();

        float late = fade(intro(0.3f));
        if (late > 0.02f) {
            String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
            int tw = font.width(time) * 2 + 16;
            glass(g, width - tw - 8, Math.round(8 - (1f - late) * 20f), tw, 24, 8, 0.30f * late, shade, 0.5f * late, -1f);
            bigText(g, time, width - tw, Math.round(13 - (1f - late) * 20f), 2f, argb(late, WHITE));
            String mods = FabricLoader.getInstance().getAllMods().size() + " mods loaded";
            g.text(font, mods, width - font.width(mods) - 8, height - 12, argb(late, muted), true);
            g.text(font, "Minecraft 26.3 (c) Mojang AB", 8, height - 12, argb(late, WHITE), true);
        }

        boolean copied = copiedAt != 0 && now - copiedAt < 2_000_000_000L;
        String note = copied ? "Folder path copied!" : Background.status;
        if (!note.isEmpty()) {
            float slide = copied ? fade((now - copiedAt) / 220_000_000f) : 1f;
            int w = font.width(note) + 14;
            g.pose().pushMatrix();
            g.pose().translate((1f - slide) * (w + 20), 0f);
            glass(g, width - w - 8, 38, w, 18, 7, 0.45f, shade, 0.8f, -1f);
            g.text(font, note, width - w, 43, argb(1f, WHITE), true);
            g.pose().popMatrix();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 || event.button() == 1) {
            for (int i = 0; i < entries.size(); i++) {
                Entry e = entries.get(i);
                if (over(e, event.x(), event.y())) {
                    pressed[i] = System.nanoTime();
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
