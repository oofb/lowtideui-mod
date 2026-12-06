package dev.lowtide;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * Text in the Minecraft-style pixel font, used only by Low UI's own screen.
 * Done with reflection so a change in Minecraft's font classes can never crash the game:
 * if anything fails, the normal game font is used instead.
 */
public final class Fonts {
    private static final Map<String, Component> CACHE = new HashMap<>();
    private static Object style;
    private static boolean tried;

    public static Component of(String text) {
        return CACHE.computeIfAbsent(text, Fonts::make);
    }

    private static Component make(String text) {
        Component plain = Component.literal(text);
        try {
            Object st = style();
            if (st == null) return plain;
            for (Method m : plain.getClass().getMethods()) {
                if (m.getName().equals("withStyle") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isInstance(st)) {
                    return (Component) m.invoke(plain, st);
                }
            }
        } catch (Throwable ignored) {
            // use the normal font
        }
        return plain;
    }

    private static synchronized Object style() {
        if (tried) return style;
        tried = true;
        try {
            Identifier id = Identifier.fromNamespaceAndPath("lowtide_ui", "pixel");
            Class<?> styleClass = Class.forName("net.minecraft.network.chat.Style");
            Object empty = styleClass.getField("EMPTY").get(null);
            for (Method m : styleClass.getMethods()) {
                if (!m.getName().equals("withFont") || m.getParameterCount() != 1) continue;
                Class<?> p = m.getParameterTypes()[0];
                Object arg = null;
                if (p.isInstance(id)) {
                    arg = id;
                } else {
                    for (Class<?> c : p.getDeclaredClasses()) {
                        if (!c.getSimpleName().equals("Resource")) continue;
                        for (Constructor<?> k : c.getConstructors()) {
                            if (k.getParameterCount() == 1 && k.getParameterTypes()[0].isInstance(id)) {
                                arg = k.newInstance(id);
                            }
                        }
                    }
                }
                if (arg != null) {
                    style = m.invoke(empty, arg);
                    return style;
                }
            }
        } catch (Throwable ignored) {
            // use the normal font
        }
        return null;
    }

    private Fonts() {}
}
