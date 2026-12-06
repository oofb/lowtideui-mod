package dev.lowtide.mixin;

import dev.lowtide.Background;
import dev.lowtide.LowtideScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shows the Lowtide background behind other menus while no world is loaded. */
@Mixin(Screen.class)
public abstract class ScreenMixin {
    @Shadow public int width;
    @Shadow public int height;

    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void lowtide$background(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (Minecraft.getInstance().level != null || (Object) this instanceof LowtideScreen) return;
        Background.draw(g, width, height, mouseX, mouseY);
        // Dim with a tint of the background's color so text stays readable.
        int accent = Background.accent;
        int tint = (accent >> 16 & 255) / 10 << 16 | (accent >> 8 & 255) / 10 << 8 | (accent & 255) / 10;
        g.fill(0, 0, width, height, 0x55000000 | tint);
        g.fill(0, 0, width, 2, 0xFF000000 | accent);
        // Frosted liquid-glass panel over the middle of the screen.
        int px = 8, py = 34, pw = width - 16, ph = Math.max(40, height - 34 - 66);
        Background.drawBlur(g, px, py, pw, ph, 10, 0);
        LowtideScreen.glass(g, px, py, pw, ph, 10, 0.12f, 0xEAF2FF, 0.0f, -1f);
        LowtideScreen.glass(g, px, py, pw, ph, 10, 0.20f, 0x0A1018, 0.30f, -1f);
        ci.cancel();
    }
}
