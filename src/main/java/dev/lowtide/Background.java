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

        int[] frame = media.poll();
        if (frame != null) {
            int w = media.width, h = media.height;
            boolean fresh = texture == null;
            if (fresh) texture = new DynamicTexture(() -> "lowtide background", new NativeImage(w, h, false));
            NativeImage pixels = texture.getPixels();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) pixels.setPixel(x, y, frame[y * w + x]);
            }
            texture.upload();
            long time = System.nanoTime();
            if (fresh) shownAt = time;
            if (fresh || time - sampledAt > 500_000_000L) {
                accent = Palette.accent(frame);
                sampledAt = time;
            }
            if (fresh) Minecraft.getInstance().getTextureManager().register(ID, texture);
        }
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
        g.pose().pushMatrix();
        g.pose().translate((screenW - dw) / 2f + panX * screenW * 0.03f, (screenH - dh) / 2f + panY * screenH * 0.03f);
        g.blit(RenderPipelines.GUI_TEXTURED, ID, 0, 0, 0, 0, dw, dh, dw, dh);
        g.pose().popMatrix();

        // Fade in each newly loaded background.
        float fade = 1f - (now - shownAt) / 700_000_000f;
        if (fade > 0.02f) g.fill(0, 0, screenW, screenH, (int) (Math.min(1f, fade) * 255) << 24 | 0x10202C);
    }
}
