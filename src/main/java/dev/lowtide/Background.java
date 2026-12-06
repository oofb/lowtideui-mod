package dev.lowtide;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/** Holds the selected file and draws it. Call from the render thread only. */
public final class Background {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("lowtide_ui", "background");

    private static final Identifier BLUR_ID = Identifier.fromNamespaceAndPath("lowtide_ui", "background_blur");
    private static final int BW = 320, BH = 180;
    private static DynamicTexture blurTex;
    private static long blurAt;
    /** Where the full-size picture was drawn last frame, in screen pixels. */
    private static int picX, picY, picW = 1, picH = 1;

    private static long zoomAt;

    /** Restarts the slow zoom-out used when a menu opens. */
    public static void replayZoom() {
        zoomAt = System.nanoTime();
    }

    private static double zoom() {
        double t = Math.min(1.0, (System.nanoTime() - zoomAt) / 1.4e9);
        return (1 - t) * (1 - t) * (1 - t);
    }

    private static CompletableFuture<Media> loading;
    private static Media media;
    private static DynamicTexture texture;
    private static boolean started;
    public static String status = "";
    /** Menu color taken from the current background, 0xRRGGBB. */
    public static int accent = Palette.NEUTRAL;

    private static long sampledAt, shownAt, drawnAt;
    private static float panX, panY;

    public static List<Path> files() {
        try (Stream<Path> s = Files.list(LowtideClient.folder)) {
            return s.filter(Files::isRegularFile).filter(Media::supported).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static Path choiceFile() {
        return LowtideClient.folder.resolve("selected.txt");
    }

    private static String selected() {
        try {
            return Files.readString(choiceFile()).trim();
        } catch (IOException e) {
            return "";
        }
    }

    public static void start() {
        if (started) {
            if (media == null && loading == null) reload();
            return;
        }
        started = true;
        reload();
    }

    private static void reload() {
        List<Path> files = files();
        if (files.isEmpty()) {
            status = "Drag a picture, GIF or video onto this window";
            return;
        }
        String name = selected();
        load(files.stream().filter(f -> f.getFileName().toString().equals(name)).findFirst().orElse(files.get(0)));
    }

    public static void load(Path file) {
        release();
        try {
            Files.writeString(choiceFile(), file.getFileName().toString());
        } catch (IOException ignored) {
            // The choice just won't be remembered.
        }
        status = "Loading " + file.getFileName() + "...";
        loading = CompletableFuture.supplyAsync(() -> {
            try {
                return Media.open(file);
            } catch (Exception e) {
                throw new RuntimeException(e.getMessage(), e);
            }
        });
    }

    public static void cycle() {
        List<Path> files = files();
        if (files.isEmpty()) return;
        String name = selected();
        int i = 0;
        while (i < files.size() && !files.get(i).getFileName().toString().equals(name)) i++;
        load(files.get((i + 1) % files.size()));
    }

    /** Frees the texture and stops ffmpeg. */
    public static void release() {
        if (loading != null) {
            loading.thenAccept(Media::close);
            loading = null;
        }
        if (media != null) media.close();
        media = null;
        if (texture != null) Minecraft.getInstance().getTextureManager().release(ID);
        texture = null;
        if (blurTex != null) Minecraft.getInstance().getTextureManager().release(BLUR_ID);
        blurTex = null;
    }

    public static void draw(GuiGraphicsExtractor g, int screenW, int screenH, int mouseX, int mouseY) {
        g.fill(0, 0, screenW, screenH, 0xFF10202C);
        if (loading != null && loading.isDone()) {
            try {
                media = loading.join();
                status = "";
            } catch (Exception e) {
                status = e.getCause() == null ? "Could not load file" : String.valueOf(e.getCause().getMessage());
            }
            loading = null;
        }
        if (media == null) return;
        if (media.error != null) status = media.error;

        int fw = media.width, fh = media.height;
        boolean updated = media.withRawFrame(raw -> {
            boolean first = ensureTexture(fw, fh);
            uploadRaw(raw, fw, fh);
            texture.upload();
            afterUpload(first);
        });
        int[] frame = null;
        if (!updated) {
            frame = media.poll();
            if (frame != null) {
                boolean first = ensureTexture(fw, fh);
                NativeImage pixels = texture.getPixels();
                for (int y = 0; y < fh; y++) {
                    for (int x = 0; x < fw; x++) pixels.setPixel(x, y, frame[y * fw + x]);
                }
                texture.upload();
                afterUpload(first);
                long time = System.nanoTime();
                if (first || time - sampledAt > 500_000_000L) {
                    accent = Palette.accent(frame);
                    sampledAt = time;
                }
            }
        }
        if (media.accentHint != -1) accent = media.accentHint;
        if (texture == null) return;

        long now = System.nanoTime();
        float ease = Math.min(1f, Math.min(0.1f, (now - drawnAt) / 1_000_000_000f) * 5f);
        drawnAt = now;
        // The picture drifts gently against the mouse.
        panX += (0.5f - (float) mouseX / screenW - panX) * ease;
        panY += (0.5f - (float) mouseY / screenH - panY) * ease;

        // Scale to cover the whole screen with a little spare room for the drift.
        double scale = 1.04 * Math.max((double) screenW / media.width, (double) screenH / media.height);
        int dw = (int) Math.ceil(media.width * scale), dh = (int) Math.ceil(media.height * scale);
        picX = Math.round((screenW - dw) / 2f + panX * screenW * 0.03f);
        picY = Math.round((screenH - dh) / 2f + panY * screenH * 0.03f);
        picW = dw;
        picH = dh;
        g.pose().pushMatrix();
        g.pose().translate((screenW - dw) / 2f + panX * screenW * 0.03f, (screenH - dh) / 2f + panY * screenH * 0.03f);
        g.blit(RenderPipelines.GUI_TEXTURED, ID, 0, 0, 0, 0, dw, dh, dw, dh);
        g.pose().popMatrix();

        // Fade in each newly loaded background.
        float fade = 1f - (now - shownAt) / 700_000_000f;
        if (fade > 0.02f) g.fill(0, 0, screenW, screenH, (int) (Math.min(1f, fade) * 255) << 24 | 0x10202C);
    }

    private static boolean ensureTexture(int w, int h) {
        if (texture != null) return false;
        texture = new DynamicTexture(() -> "lowtide background", new NativeImage(w, h, false));
        return true;
    }

    private static void afterUpload(boolean first) {
        if (!first) return;
        shownAt = System.nanoTime();
        Minecraft.getInstance().getTextureManager().register(ID, texture);
    }

    private static java.lang.reflect.Method pointerMethod;
    private static boolean pointerTried;

    /** Copies RGBA bytes straight into the texture's memory when possible; falls back to pixel by pixel. */
    private static void uploadRaw(byte[] raw, int w, int h) {
        NativeImage pixels = texture.getPixels();
        try {
            if (!pointerTried) {
                pointerTried = true;
                for (String name : new String[] {"getPointer", "pointer"}) {
                    try {
                        pointerMethod = NativeImage.class.getMethod(name);
                        break;
                    } catch (NoSuchMethodException ignored) {
                        // try the next name
                    }
                }
            }
            if (pointerMethod != null) {
                long ptr = (Long) pointerMethod.invoke(pixels);
                if (ptr != 0L) {
                    org.lwjgl.system.MemoryUtil.memByteBuffer(ptr, w * h * 4).put(raw, 0, w * h * 4);
                    return;
                }
            }
        } catch (Throwable t) {
            pointerMethod = null;
        }
        for (int i = 0, p = 0; i < w * h; i++, p += 4) {
            pixels.setPixel(i % w, i / w, 0xFF000000 | (raw[p] & 255) << 16 | (raw[p + 1] & 255) << 8 | (raw[p + 2] & 255));
        }
    }

    /** Reloads the chosen file, e.g. after the video quality changed. */
    public static void restart() {
        release();
        reload();
    }

    /** Downsamples a frame to BW x BH and blurs it heavily. */
    private static int[] blurred(int[] src, int w, int h) {
        int[] px = new int[BW * BH];
        for (int y = 0; y < BH; y++) {
            for (int x = 0; x < BW; x++) {
                int sx = x * w / BW, sy = y * h / BH, sx2 = Math.min(w - 1, sx + w / BW / 2), sy2 = Math.min(h - 1, sy + h / BH / 2);
                int a = src[sy * w + sx], b = src[sy * w + sx2], c = src[sy2 * w + sx], d = src[sy2 * w + sx2];
                int out = 0xFF000000;
                for (int sh = 0; sh <= 16; sh += 8) {
                    out |= ((a >> sh & 255) + (b >> sh & 255) + (c >> sh & 255) + (d >> sh & 255)) / 4 << sh;
                }
                px[y * BW + x] = out;
            }
        }
        for (int pass = 0; pass < 3; pass++) {
            px = box(px, true, 5);
            px = box(px, false, 5);
        }
        return px;
    }

    private static int[] box(int[] in, boolean horizontal, int r) {
        int[] out = new int[in.length];
        int len = horizontal ? BW : BH, lines = horizontal ? BH : BW;
        for (int line = 0; line < lines; line++) {
            for (int i = 0; i < len; i++) {
                int rs = 0, gs = 0, bs = 0, n = 0;
                for (int k = Math.max(0, i - r); k <= Math.min(len - 1, i + r); k++) {
                    int p = horizontal ? in[line * BW + k] : in[k * BW + line];
                    rs += p >> 16 & 255;
                    gs += p >> 8 & 255;
                    bs += p & 255;
                    n++;
                }
                int v = 0xFF000000 | rs / n << 16 | gs / n << 8 | bs / n;
                if (horizontal) out[line * BW + i] = v;
                else out[i * BW + line] = v;
            }
        }
        return out;
    }

    private static int cornerInset(int i, int h, int r) {
        int d = Math.min(i, h - 1 - i);
        if (d >= r) return 0;
        double dy = r - d - 0.5;
        return (int) Math.ceil(r - Math.sqrt(r * r - dy * dy));
    }

    /** Draws the blurred background inside a rounded rectangle. offsetX is any sideways slide applied to the panel. */
    public static void drawBlur(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int offsetX) {
        if (blurTex == null || w <= 0 || h <= 0) return;
        for (int i = 0; i < h; i++) {
            int in = cornerInset(i, h, r);
            g.blit(RenderPipelines.GUI_TEXTURED, BLUR_ID, x + in, y + i,
                    x + offsetX + in - picX, y + i - picY, w - 2 * in, 1, picW, picH);
        }
    }

    private static int argb(float alpha, int rgb) {
        return (int) (Math.max(0f, Math.min(1f, alpha)) * 255) << 24 | rgb;
    }

    /** Frosted, rounded glass: soft body, bright rim and top highlight. shine below 0 means none. */
    public static void glass(GuiGraphicsExtractor g, int x, int y, int w, int h, int r,
                             float alpha, int tint, float rim, float shine) {
        for (int i = 0; i < h; i++) {
            int in = cornerInset(i, h, r);
            float t = h <= 1 ? 0f : (float) i / (h - 1);
            g.fill(x + in, y + i, x + w - in, y + i + 1, argb(alpha * (1.35f - 0.7f * t), tint));
        }
        if (rim <= 0f) return;
        for (int i = 0; i < h; i++) {
            int in = cornerInset(i, h, r);
            float a = rim * (i < h / 2 ? 1f : 0.55f);
            if (i == 0 || i == h - 1) {
                g.fill(x + in, y + i, x + w - in, y + i + 1, argb(a, 0xFFFFFF));
            } else {
                int near = cornerInset(i < h / 2 ? i - 1 : i + 1, h, r);
                int cap = Math.max(1, near - in + 1);
                g.fill(x + in, y + i, x + in + cap, y + i + 1, argb(a, 0xFFFFFF));
                g.fill(x + w - in - cap, y + i, x + w - in, y + i + 1, argb(a, 0xFFFFFF));
            }
        }
    }
}
