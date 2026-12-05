package dev.lowtide;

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
import java.util.ArrayList;
import java.util.List;

public final class LowtideScreen extends Screen {
    private record Entry(String label, int y, int h, float scale, Runnable action) {}

    private final List<Entry> entries = new ArrayList<>();
    private final float[] hover = new float[6];

    public LowtideScreen() {
        super(Component.literal("Lowtide UI"));
    }

    @Override
    protected void init() {
        Background.start();
        entries.clear();
        int y = Math.max(62, height / 2 - 55);
        entries.add(new Entry("PLAY", y, 28, 2f, () -> minecraft.gui.setScreen(new SelectWorldScreen(this))));
        y += 34;
        y = add("Multiplayer", y, () -> minecraft.gui.setScreen(new JoinMultiplayerScreen(this)));
        y = add("Options", y, () -> minecraft.gui.setScreen(new OptionsScreen(this, minecraft.options, false)));
        y = add("Next background", y, Background::cycle);
        y = add("Copy media folder path", y,
                () -> minecraft.keyboardHandler.setClipboard(LowtideClient.folder.toAbsolutePath().toString()));
        add("Quit", y, minecraft::stop);
    }

    private int add(String label, int y, Runnable action) {
        entries.add(new Entry(label, y, 18, 1f, action));
        return y + 20;
    }

    private boolean over(Entry e, double mx, double my) {
        return mx >= 12 && mx < 150 && my >= e.y && my < e.y + e.h;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        Background.draw(g, width, height);
        // Soft shade behind the menu, fading out to the right.
        int panel = Math.min(width, 240);
        for (int x = 0; x < panel; x += 4) {
            float t = 1f - (float) x / panel;
            g.fill(x, 0, Math.min(x + 4, panel), height, (int) (190 * t) << 24);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int top = Math.max(8, entries.get(0).y - 48);
        g.text(font, "LOWTIDE UI", 16, top, 0xFFFFFFFF, true);
        g.text(font, "Java Edition", 16, top + 12, 0xFFB8D8E8, true);
        g.fill(16, top + 28, 150, top + 29, 0xAAFFFFFF);
        g.fill(14, top + 26, 19, top + 31, 0xFFFFFFFF);

        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            float target = over(e, mouseX, mouseY) ? 1f : 0f;
            hover[i] += (target - hover[i]) * Math.min(1f, delta * 0.5f);
            int shift = Math.round(hover[i] * 6);
            if (hover[i] > 0.05f) g.fill(12, e.y + 2, 14, e.y + e.h - 2, 0xFF7FE0E8);
            g.pose().pushMatrix();
            g.pose().translate(20 + shift, e.y + (e.h - 8 * e.scale) / 2);
            g.pose().scale(e.scale, e.scale);
            g.text(font, e.label, 0, 0, target > 0 ? 0xFF7FE0E8 : 0xFFFFFFFF, true);
            g.pose().popMatrix();
        }
        g.text(font, "Minecraft 26.3 (c) Mojang AB", 8, height - 12, 0xFFFFFFFF, true);
        if (!Background.status.isEmpty()) {
            g.text(font, Background.status, width - font.width(Background.status) - 8, 8, 0xFFFFFFFF, true);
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
        Background.release();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
