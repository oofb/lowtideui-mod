package dev.lowtide;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.TitleScreen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class LowtideClient implements ClientModInitializer {
    public static Path folder;

    @Override
    public void onInitializeClient() {
        folder = FabricLoader.getInstance().getConfigDir().resolve("lowtide");
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            throw new IllegalStateException("Could not create " + folder, e);
        }
        Settings.load(folder.resolve("settings.properties"));
        // Free the video once a world is loaded.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level != null) Background.release();
        });
        // Swap the vanilla title screen for ours on the next tick.
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof TitleScreen) {
                client.execute(() -> {
                    if (client.gui.screen() == screen) client.gui.setScreen(new LowtideScreen());
                });
            }
        });
    }
}
