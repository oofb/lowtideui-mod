package dev.lowtide;

import net.minecraft.network.chat.Component;

/** Text for Low UI's own screen. Uses the normal Minecraft font. */
public final class Fonts {
    public static Component of(String text) {
        return Component.literal(text);
    }

    private Fonts() {}
}
