package com.orphix.client.mixin;

import com.orphix.client.OrphixConfig;
import com.orphix.client.screen.OrphixMenuScreen;
import com.orphix.client.screen.OrphixPauseScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Replaces the vanilla title screen and pause screen with the ORPHIX versions. */
@Mixin(Minecraft.class)
public class GuiMixin {

    /** Catches a title or pause screen handed to setScreen by name. */
    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen orphix$menu(Screen screen) {
        return orphix$swap(screen);
    }

    /**
     * Catches the screen Minecraft substitutes for itself.
     *
     * <p>setScreen(null) with no level loaded writes {@code new TitleScreen()} into the
     * argument slot, which happens after the HEAD injection above has already run. Without
     * this second hook, closing any screen back to the main menu showed the vanilla title
     * screen instead of the ORPHIX one.
     */
    @ModifyVariable(method = "setScreen", at = @At("STORE"), argsOnly = true)
    private Screen orphix$substitutedMenu(Screen screen) {
        return orphix$swap(screen);
    }

    private static Screen orphix$swap(Screen screen) {
        if (!OrphixConfig.get().customMainMenu) return screen;
        // the ORPHIX screens are not subclasses of these, so this cannot loop
        if (screen instanceof TitleScreen) return new OrphixMenuScreen();
        if (screen instanceof PauseScreen) return new OrphixPauseScreen();
        return screen;
    }
}
